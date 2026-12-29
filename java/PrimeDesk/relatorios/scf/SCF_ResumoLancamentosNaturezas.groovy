package PrimeDesk.relatorios.scf;

import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;

import br.com.multiorm.ColumnType;
import br.com.multitec.utils.DateUtils;
import br.com.multitec.utils.Utils;
import br.com.multitec.utils.ValidacaoException;
import br.com.multitec.utils.collections.TableMap;
import sam.core.variaveis.MDate;
import sam.model.entities.ab.Abf10;
import sam.model.entities.da.Dab01;
import sam.model.entities.da.Dab10;
import sam.server.samdev.relatorio.DadosParaDownload;
import sam.server.samdev.relatorio.RelatorioBase;
import sam.server.samdev.utils.Parametro;

public class SCF_ResumoLancamentosNaturezas extends RelatorioBase {
    @Override
    public String getNomeTarefa() {
        return "SCF - Resumo dos Lançamentos por Natureza";
    }

    @Override
    public Map<String, Object> criarValoresIniciais() {
        Map<String, Object> filtrosDefault = new HashMap<>();
        filtrosDefault.put("periodo", DateUtils.getStartAndEndMonth(MDate.date()));
        filtrosDefault.put("grau1", true);
        filtrosDefault.put("grau2", true);
        filtrosDefault.put("grau3", true);
        return Utils.map("filtros", filtrosDefault);
    }

    @Override
    public DadosParaDownload executar() {
        boolean exibeTotalGeral = getBoolean("totalGeral");
        List<Long> idsContasCorrentes = getListLong("contaCorrente");
        List<Long> idsNaturezas = getListLong("naturezas");
        LocalDate[] dataPeriodo = obterPeriodo("periodo");
        Boolean grau1 = getBoolean("grau1");
        Boolean grau2 = getBoolean("grau2");
        Boolean grau3 = getBoolean("grau3");
        List<TableMap> dados = new ArrayList<>();
        if (dataPeriodo == null) interromper("Necessário informar o período.");

        DateTimeFormatter formatoData = DateTimeFormatter.ofPattern("dd/MM/yyyy");
        params.put("TITULO_RELATORIO", "Resumo dos Lançamentos por Naturezas");
        params.put("EMPRESA", getVariaveis().getAac10().getAac10na());
        params.put("PERIODO", "Período: " + dataPeriodo[0].format(formatoData) + " à " + dataPeriodo[1].format(formatoData));

        Integer[] qtDigGrau = verificarGraus("ABF10", "ESTRNATUREZA");
        qtDigGrau = filtrarGrausPorChecks(qtDigGrau, grau1, grau2, grau3);

        List<TableMap> lancamentos = obterDadosRelatorio(idsNaturezas, idsContasCorrentes, dataPeriodo);

        // Com total geral há um único bloco; sem ele, um bloco para cada conta corrente
        Map<Long, List<TableMap>> lancamentosPorConta = new LinkedHashMap<>();
        for (lancamento in lancamentos) {
            Long idConta = exibeTotalGeral ? 0L : lancamento.getLong("dab01id");
            if (idConta == null) continue; // Lançamento sem conta corrente só aparece no total geral
            if (!lancamentosPorConta.containsKey(idConta)) lancamentosPorConta.put(idConta, new ArrayList<TableMap>());
            lancamentosPorConta.get(idConta).add(lancamento);
        }

        for (bloco in lancamentosPorConta.entrySet()) {
            BigDecimal saldoAnterior = exibeTotalGeral ? buscarSaldoAnteriorGeral(idsContasCorrentes, dataPeriodo) : buscarSaldoAnteriorConta(bloco.key, dataPeriodo);
            BigDecimal saldo = BigDecimal.ZERO;
            Map<String, BigDecimal> valores = new TreeMap<>(); // Ordenado pelo código, com o grau superior antes dos inferiores
            Map<String, String> nomes = new HashMap<>();

            for (lancamento in bloco.value) {
                BigDecimal valor = lancamento.getBigDecimal_Zero("valornatureza");
                if (lancamento.getInteger("dab10mov") != 0) valor = valor.negate();
                saldo = saldo.add(valor);

                String codigo = lancamento.getString("abf10codigo");
                if (codigo == null) codigo = "";
                nomes.put(codigo, codigo == "" ? "Sem natureza" : lancamento.getString("abf10nome"));

                Set<String> codigosGrau = new LinkedHashSet<>();
                for (digitos in qtDigGrau) {
                    codigosGrau.add(codigo.substring(0, Math.min(digitos, codigo.length())));
                }
                for (codigoGrau in codigosGrau) {
                    valores.put(codigoGrau, (valores.get(codigoGrau) ?: BigDecimal.ZERO).add(valor));
                }
            }

            for (item in valores.entrySet()) {
                if (!nomes.containsKey(item.key)) {
                    Abf10 natureza = buscarNatPeloCodigo(item.key);
                    nomes.put(item.key, natureza != null ? natureza.abf10nome : "");
                }

                TableMap tm = new TableMap();
                tm.put("dab01codigo", bloco.value[0].getString("dab01codigo"));
                tm.put("dab01nome", bloco.value[0].getString("dab01nome"));
                tm.put("abf10codigo", item.key);
                tm.put("abf10nome", nomes.get(item.key));
                tm.put("valorNatureza", item.value.setScale(2, RoundingMode.HALF_UP));
                tm.put("saldoAnterior", saldoAnterior);
                tm.put("valorTotalPeri", saldo.setScale(2, RoundingMode.HALF_UP));
                tm.put("valorTotalNat", saldoAnterior.add(saldo).setScale(2, RoundingMode.HALF_UP));
                dados.add(tm);
            }
        }

        if (exibeTotalGeral) {
            return gerarPDF("SCF_ResumoLancamentosNaturezas_R2", dados);
        }

        return gerarPDF("SCF_ResumoLancamentosNaturezas", dados);
    }

    // Período com apenas uma das datas preenchida: completa a outra ponta, para não dar erro nem ignorar o filtro
    private LocalDate[] obterPeriodo(String filtro) {
        LocalDate[] datas = getIntervaloDatas(filtro);
        if (datas == null || (datas[0] == null && datas[1] == null)) return null;
        if (datas[0] == null) datas[0] = LocalDate.of(1900, 1, 1);
        if (datas[1] == null) datas[1] = LocalDate.of(2999, 12, 31);
        return datas;
    }

    private List<TableMap> obterDadosRelatorio(List<Long> idsNaturezas, List<Long> idsContasCorrentes, LocalDate[] dataPeriodo) {
        String whereNaturezas = !Utils.isEmpty(idsNaturezas) ? "AND abf10id IN (:idsNaturezas) " : "";
        String whereContasCorrentes = !Utils.isEmpty(idsContasCorrentes) ? "AND dab01id IN (:idsContasCorrentes) " : "";

        Parametro parametroContas = !Utils.isEmpty(idsContasCorrentes) ? Parametro.criar("idsContasCorrentes", idsContasCorrentes) : null;
        Parametro parametroNaturezas = !Utils.isEmpty(idsNaturezas) ? Parametro.criar("idsNaturezas", idsNaturezas) : null;

        // Quando o lançamento usa mais de uma conta, o valor da natureza é dividido na proporção de cada conta
        String sql = "SELECT dab10id, dab10011id, dab10mov, abf10codigo, abf10nome, dab01id, dab01codigo, dab01nome, " +
                "dab10011valor * COALESCE(dab1002valor / NULLIF((SELECT SUM(total.dab1002valor) FROM dab1002 AS total WHERE total.dab1002lct = dab10id), 0), 1) AS valornatureza " +
                "FROM dab10011 " +
                "INNER JOIN dab1001 ON dab1001id = dab10011depto " +
                "INNER JOIN dab10 ON dab10id = dab1001lct " +
                "LEFT JOIN dab1002 ON dab1002lct = dab10id " +
                "LEFT JOIN dab01 ON dab01id = dab1002cc " +
                "LEFT JOIN abf10 ON abf10id = dab10011nat " +
                "WHERE dab10data BETWEEN :dtInicial AND :dtFinal " +
                whereNaturezas +
                whereContasCorrentes +
                getSamWhere().getWherePadrao("AND", Dab10.class) + " " +
                "ORDER BY dab01codigo, dab01id, abf10codigo, dab10id, dab10011id";

        return getAcessoAoBanco().buscarListaDeTableMap(sql, Parametro.criar("dtInicial", dataPeriodo[0]), Parametro.criar("dtFinal", dataPeriodo[1]), parametroContas, parametroNaturezas);
    }

    private BigDecimal buscarSaldoAnteriorGeral(List<Long> idsContasCorrentes, LocalDate[] dataPeriodo) {
        // Sem filtro de conta corrente, busca o saldo de todas
        String whereContasCorrentes = !Utils.isEmpty(idsContasCorrentes) ? "AND dab01id IN (:idsContasCorrentes) " : "";
        String sql = "SELECT dab01id FROM dab01 " + getSamWhere().getWherePadrao("WHERE", Dab01.class) + " " + whereContasCorrentes;
        List<Long> idsContas = getAcessoAoBanco().obterListaDeLong(sql, !Utils.isEmpty(idsContasCorrentes) ? Parametro.criar("idsContasCorrentes", idsContasCorrentes) : null);

        BigDecimal saldoAnterior = BigDecimal.ZERO;
        for (idConta in idsContas) {
            saldoAnterior = saldoAnterior.add(buscarSaldoAnteriorConta(idConta, dataPeriodo));
        }

        return saldoAnterior;
    }

    private BigDecimal buscarSaldoAnteriorConta(Long idConta, LocalDate[] dtLancamentos) {
        BigDecimal saldoInicial = buscarSaldoInicial(idConta);

        BigDecimal entradas = obterTotalLancamentos(dtLancamentos, idConta, 0);
        BigDecimal saidas = obterTotalLancamentos(dtLancamentos, idConta, 1);

        return (saldoInicial + entradas) - saidas;
    }

    private BigDecimal buscarSaldoInicial(Long idConta) {
        Parametro parametroConta = Parametro.criar("idConta", idConta);

        String sql = "SELECT COALESCE(SUM(dab0101saldo), 0) " +
                "FROM dab01 " +
                "INNER JOIN dab0101 ON dab0101cc = dab01id " +
                "WHERE dab0101mes = 0 AND dab0101ano = 0 " +
                "AND dab0101cc = :idConta " +
                getSamWhere().getWherePadrao("AND", Dab01.class);

        return getAcessoAoBanco().obterBigDecimal(sql, parametroConta);
    }

    private BigDecimal obterTotalLancamentos(LocalDate[] dtLancamentos, Long idConta, Integer mov) {
        Parametro parametroConta = Parametro.criar("idConta", idConta);
        Parametro parametroMov = Parametro.criar("mov", mov);
        Parametro parametroDtInicial = Parametro.criar("dtInicial", dtLancamentos[0]);

        String sql = "SELECT COALESCE(SUM(dab1002valor), 0) " +
                "FROM dab10 " +
                "INNER JOIN dab1002 ON dab1002lct = dab10id " +
                "WHERE dab1002cc = :idConta " +
                "AND dab10mov = :mov " +
                "AND dab10data < :dtInicial";

        return getAcessoAoBanco().obterBigDecimal(sql, parametroConta, parametroMov, parametroDtInicial);
    }

    private Abf10 buscarNatPeloCodigo(String abf10codigo) {
        return getSession().createQuery("SELECT abf10id, abf10codigo, abf10nome",
                " FROM Abf10",
                " WHERE LOWER(abf10codigo) = :abf10codigo",
                getSamWhere().getWherePadrao("AND", Abf10.class))
                .setParameter("abf10codigo", abf10codigo.toLowerCase())
                .getUniqueResult(ColumnType.ENTITY);
    }

    private Integer[] verificarGraus(String aplic, String param) {
        String parametros = getAcessoAoBanco().buscarParametro(param, aplic);
        int[] qtDig = null;

        if (parametros != null) {
            StringTokenizer strToken = new StringTokenizer(parametros, "|");
            int qtGrau = strToken.countTokens();

            if (qtGrau < 2 || qtGrau > 12) throw new ValidacaoException("A estrutura de código de contas deve ser no mínimo 2 e no máximo 12 graus.");

            qtDig = new int[qtGrau];

            int i = 0;
            while (strToken.hasMoreTokens()) {
                int digitos = strToken.nextToken().length();
                if (i > 0) {
                    qtDig[i] = qtDig[i - 1] + digitos;
                } else {
                    qtDig[i] = digitos;
                }
                i++;
            }
        }

        if (qtDig == null) interromper("Necessário configurar a estrutura de códigos das naturezas (parâmetro ESTRNATUREZA).");

        return qtDig;
    }

    private Integer[] filtrarGrausPorChecks(Integer[] qtDig, boolean grau1, boolean grau2, boolean grau3) {
        Integer[] resultado = new Integer[qtDig.length];
        int index = 0;
        for (int i = 0; i < qtDig.length; i++) {
            if (!grau1 && i == 0) continue;
            if (!grau2 && i == 1) continue;
            if (!grau3 && i == 2) continue;

            resultado[index] = qtDig[i];
            index++;
        }

        return resultado.findAll { it != null };
    }
}
//meta-sis-eyJkZXNjciI6IlNDRiAtIFJlc3VtbyBkb3MgTGFuw6dhbWVudG9zIFBvciBOYXR1cmV6YSIsInRpcG8iOiJyZWxhdG9yaW8ifQ==
//meta-sis-eyJkZXNjciI6IlNDRiAtIFJlc3VtbyBkb3MgTGFuw6dhbWVudG9zIFBvciBOYXR1cmV6YSIsInRpcG8iOiJyZWxhdG9yaW8ifQ==
