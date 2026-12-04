package PrimeDesk.java.scf;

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
        boolean exibeTotalGeral = get("totalGeral");
        List<Long> idsContasCorrentes = getListLong("contaCorrente");
        List<Long> idsNaturezas = getListLong("naturezas");
        LocalDate[] dataPeriodo = getIntervaloDatas("periodo");
        Boolean grau1 = getBoolean("grau1");
        Boolean grau2 = getBoolean("grau2");
        Boolean grau3 = getBoolean("grau3");
        List<TableMap> dados = new ArrayList<>();

        DateTimeFormatter formatoData = DateTimeFormatter.ofPattern("dd/MM/yyyy");
        params.put("TITULO_RELATORIO", "Resumo dos Lançamentos por Naturezas");
        params.put("EMPRESA", getVariaveis().getAac10().getAac10na());
        params.put("PERIODO", "Período: " + dataPeriodo[0].format(formatoData) + " à " + dataPeriodo[1].format(formatoData));

        Integer[] qtDigGrau = verificarGraus("ABF10", "ESTRNATUREZA");
        qtDigGrau = filtrarGrausPorChecks(qtDigGrau, grau1, grau2, grau3);

        BigDecimal saldo = BigDecimal.ZERO;
        BigDecimal saldoAnterior = BigDecimal.ZERO;
        String codigoConta = null;

        List<TableMap> dadosRel = obterDadosRelatorio(idsNaturezas, idsContasCorrentes, dataPeriodo, exibeTotalGeral);
        List<String> graus = new ArrayList<>();

        if (exibeTotalGeral) {
            // Sem filtro de conta corrente, busca o saldo todo
            String whereContasCorrentes = !Utils.isEmpty(idsContasCorrentes) ? "AND dab01id IN (:idsContasCorrentes) " : "";
            String sqlSaldoContas = "SELECT dab01id FROM dab01 " + getSamWhere().getWherePadrao("WHERE", Dab01.class) + " " + whereContasCorrentes;
            List<Long> idsContas = getAcessoAoBanco().obterListaDeLong(sqlSaldoContas, !Utils.isEmpty(idsContasCorrentes) ? Parametro.criar("idsContasCorrentes", idsContasCorrentes) : null);

            saldoAnterior = BigDecimal.ZERO;
            for (idConta in idsContas) {
                saldoAnterior = saldoAnterior.add(buscarSaldoAnteriorConta(idConta, dataPeriodo, null));
            }
        }

        for (TableMap mapDados : dadosRel) {
            for (int k = 0; k < qtDigGrau.size(); k++) {
                Integer indexOfTm = null;

                String grauNatureza = mapDados.getString("abf10codigo").substring(0, qtDigGrau[k]);
                TableMap tm = new TableMap();
                if (!Utils.isEmpty(dados)) {
                    TableMap find = null;
                    if (exibeTotalGeral) {
                        find = dados.stream()
                                .filter({ f -> f.getString("abf10codigo").equalsIgnoreCase(mapDados.getString("abf10codigo")) })
                                .findFirst().orElse(null);
                    } else {
                        find = dados.stream()
                                .filter({ f -> f.getString("abf10codigo").equalsIgnoreCase(mapDados.getString("abf10codigo")) })
                                .filter({ f -> f.getString("dab01codigo").equalsIgnoreCase(mapDados.getString("dab01codigo")) })
                                .findFirst().orElse(null);
                    }
                    if (find != null) {
                        tm = find;
                        indexOfTm = dados.indexOf(tm);
                    }
                }

                if (tm.getBigDecimal("valorNatureza") == null) tm.put("valorNatureza", BigDecimal.ZERO);

                if (!exibeTotalGeral) {
                    if (mapDados.getString("dab01codigo") == null) continue; //interromper("Existem lançamentos financeiros sem conta corrente.");
                    tm.put("codigoConta", mapDados.getString("dab01codigo"));
                    if (!tm.getString("codigoConta").equalsIgnoreCase(codigoConta)) {
                        saldo = BigDecimal.ZERO;
                        graus.clear();
                        saldoAnterior = buscarSaldoAnteriorConta(mapDados.getLong("dab01id"), dataPeriodo, null);
                        if (saldoAnterior == BigDecimal.ZERO) {
                            saldoAnterior = buscarSaldoInicial(mapDados.getLong("dab01id"), null);
                        }
                    }
                }

                if (mapDados.getString("abf10codigo") != grauNatureza) {
                    if (graus.contains(grauNatureza)) continue;
                    Abf10 natureza = buscarNatPeloCodigo(grauNatureza);

                    List<Long> contasTotal = exibeTotalGeral ? idsContasCorrentes : [mapDados.getLong("dab01id")];
                    List<TableMap> totalNatureza = buscarTotalNatureza(contasTotal, idsNaturezas, dataPeriodo, qtDigGrau[k], grauNatureza);

                    for (TableMap map : totalNatureza) {
                        tm.put("dab01codigo", mapDados.getString("dab01codigo"));
                        tm.put("dab01nome", mapDados.getString("dab01nome"));
                        tm.put("abf10codigo", natureza == null ? mapDados.getString("abf10codigo") : natureza.abf10codigo);
                        tm.put("abf10nome", natureza == null ? mapDados.getString("abf10nome") : natureza.abf10nome);
                        if (map.getInteger("dab10mov").equals(0)) {
                            tm.put("valorNatureza", tm.getBigDecimal("valorNatureza").add(map.getBigDecimal("valorNatureza")));
                        } else {
                            tm.put("valorNatureza", tm.getBigDecimal("valorNatureza").add(map.getBigDecimal("valorNatureza") * -1));
                        }
                    }
                } else {
                    tm.put("dab01codigo", mapDados.getString("dab01codigo"));
                    tm.put("dab01nome", mapDados.getString("dab01nome"));
                    tm.put("abf10codigo", mapDados.getString("abf10codigo"));
                    tm.put("abf10nome", mapDados.getString("abf10nome"));

                    BigDecimal valorNatureza = tm.getBigDecimal("valorNatureza") != null ? tm.getBigDecimal("valorNatureza") : BigDecimal.ZERO;
                    if (mapDados.getInteger("dab10mov").equals(0)) {
                        tm.put("valorNatureza", valorNatureza.add(mapDados.getBigDecimal("valorNatureza")));
                        saldo = saldo.add(mapDados.getBigDecimal("valorNatureza"));
                    } else {
                        tm.put("valorNatureza", valorNatureza.add(mapDados.getBigDecimal("valorNatureza") * -1));
                        saldo = saldo.subtract(mapDados.getBigDecimal("valorNatureza"));
                    }
                }

                tm.put("valorTotalPeri", saldo);
                tm.put("valorTotalNat", saldoAnterior.add(saldo));
                tm.put("saldoAnterior", saldoAnterior);
                codigoConta = mapDados.getString("dab01codigo");
                if (indexOfTm == null) dados.add(tm);
                graus.add(grauNatureza);
            }
        }

        if (exibeTotalGeral) {
            return gerarPDF("SCF_ResumoLancamentosNaturezas_R2", dados);
        }

        return gerarPDF("SCF_ResumoLancamentosNaturezas", dados);
    }

    private List<TableMap> obterDadosRelatorio(List<Long> idsNaturezas, List<Long> idsContasCorrentes, LocalDate[] dataPeriodo, boolean exibeTotalGeral) {
        String wherePeriodoData = dataPeriodo != null && dataPeriodo.size() > 0 ? "AND dab10data BETWEEN :dtInicial AND :dtFinal " : "";
        String whereNaturezas = idsNaturezas != null && idsNaturezas.size() > 0 ? "AND abf10id IN (:idsNaturezas) " : "";
        String whereContasCorrentes = idsContasCorrentes != null && idsContasCorrentes.size() > 0 ? "AND dab01id IN (:idsContasCorrentes) " : "";

        Parametro parametroDtInicial = dataPeriodo != null && dataPeriodo.size() > 0 ? Parametro.criar("dtInicial", dataPeriodo[0]) : null;
        Parametro parametroDtFinal = dataPeriodo != null && dataPeriodo.size() > 0 ? Parametro.criar("dtFinal", dataPeriodo[1]) : null;
        Parametro parametroContas = idsContasCorrentes != null && idsContasCorrentes.size() > 0 ? Parametro.criar("idsContasCorrentes", idsContasCorrentes) : null;
        Parametro parametroNaturezas = idsNaturezas != null && idsNaturezas.size() > 0 ? Parametro.criar("idsNaturezas", idsNaturezas) : null;

        String select;
        String orderBy;
        if (exibeTotalGeral) {
            select = "SELECT DISTINCT dab10id, abf10codigo, abf10nome, dab10mov, dab10011valor AS valornatureza ";
            orderBy = "ORDER BY abf10codigo, abf10nome";
        } else {
            select = "SELECT DISTINCT dab10id, dab01id, dab01codigo, dab01nome, abf10codigo, abf10nome, dab10mov, dab10011valor AS valornatureza ";
            orderBy = "ORDER BY dab01codigo, abf10codigo";
        }

        String sql = select +
                "FROM dab10011 " +
                "INNER JOIN dab1001 ON dab1001id = dab10011depto " +
                "INNER JOIN dab10 ON dab10id = dab1001lct " +
                "LEFT JOIN abf20 ON abf20id = dab10plf " +
                "LEFT JOIN dab1002 ON dab1002lct = dab10id " +
                "LEFT JOIN dab01 ON dab01id = dab1002cc " +
                "LEFT JOIN abf10 ON abf10id = dab10011nat " +
                "WHERE TRUE " +
                wherePeriodoData +
                whereNaturezas +
                whereContasCorrentes +
                getSamWhere().getWherePadrao("AND", Dab10.class) + " " +
                orderBy;

        return getAcessoAoBanco().buscarListaDeTableMap(sql, parametroDtInicial, parametroDtFinal, parametroContas, parametroNaturezas);
    }

    private List<TableMap> buscarTotalNatureza(List<Long> idsContasCorrentes, List<Long> idsNaturezas, LocalDate[] dataPeriodo, Integer grau, String codNatureza) {
        String wherePeriodoData = dataPeriodo != null ? "AND dab10data BETWEEN :dtInicial AND :dtFinal " : "";
        String whereContasCorrentes = idsContasCorrentes != null && idsContasCorrentes.size() > 0 ? "AND dab01id IN (:idsContasCorrentes) " : "";
        String whereCodNatureza = grau != null ? "AND SUBSTRING(abf10codigo, 1, " + grau + ") = :codigo " : "";
        String whereNaturezas = idsNaturezas != null && idsNaturezas.size() > 0 ? "AND abf10id IN (:idsNaturezas) " : "";

        Parametro parametroDtInicial = dataPeriodo != null ? Parametro.criar("dtInicial", dataPeriodo[0]) : null;
        Parametro parametroDtFinal = dataPeriodo != null ? Parametro.criar("dtFinal", dataPeriodo[1]) : null;
        Parametro parametroContas = idsContasCorrentes != null && idsContasCorrentes.size() > 0 ? Parametro.criar("idsContasCorrentes", idsContasCorrentes) : null;
        Parametro parametroCodNatureza = grau != null ? Parametro.criar("codigo", codNatureza) : null;
        Parametro parametroNaturezas = idsNaturezas != null && idsNaturezas.size() > 0 ? Parametro.criar("idsNaturezas", idsNaturezas) : null;

        String sql = "SELECT DISTINCT dab10id, abf10codigo, dab10011valor AS valornatureza, dab10mov " +
                "FROM dab10011 " +
                "INNER JOIN dab1001 ON dab1001id = dab10011depto " +
                "INNER JOIN dab10 ON dab10id = dab1001lct " +
                "LEFT JOIN abf20 ON abf20id = dab10plf " +
                "LEFT JOIN dab1002 ON dab1002lct = dab10id " +
                "LEFT JOIN dab01 ON dab01id = dab1002cc " +
                "INNER JOIN abf10 ON abf10id = dab10011nat " +
                "WHERE TRUE " +
                wherePeriodoData +
                whereContasCorrentes +
                whereCodNatureza +
                whereNaturezas +
                getSamWhere().getWherePadrao("AND", Dab10.class);

        return getAcessoAoBanco().buscarListaDeTableMap(sql, parametroDtInicial, parametroDtFinal, parametroContas, parametroCodNatureza, parametroNaturezas);
    }

    private BigDecimal buscarSaldoAnteriorConta(Long idConta, LocalDate[] dtLancamentos, List<Long> idsEmpresas) {
        BigDecimal saldoInicial = buscarSaldoInicial(idConta, idsEmpresas);

        BigDecimal entradas = obterTotalLancamentos(dtLancamentos, idConta, 0);
        BigDecimal saidas = obterTotalLancamentos(dtLancamentos, idConta, 1);

        return (saldoInicial + entradas) - saidas;
    }

    private BigDecimal buscarSaldoInicial(Long idConta, List<Long> idsEmpresas) {
        String whereEmpresa = idsEmpresas != null && idsEmpresas.size() > 0 ? "AND dab01gc IN (:idsEmpresas) " : "AND dab01gc = :idEmpresa ";

        Parametro parametroConta = Parametro.criar("idConta", idConta);
        Parametro parametroEmpresa = idsEmpresas != null && idsEmpresas.size() > 0 ? Parametro.criar("idsEmpresas", idsEmpresas) : Parametro.criar("idEmpresa", obterEmpresaAtiva().getAac10id());

        String sql = "SELECT COALESCE(SUM(dab0101saldo), 0) " +
                "FROM dab01 " +
                "INNER JOIN dab0101 ON dab0101cc = dab01id " +
                "WHERE dab0101mes = 0 AND dab0101ano = 0 " +
                "AND dab0101cc = :idConta " +
                whereEmpresa;

        return getAcessoAoBanco().obterBigDecimal(sql, parametroConta, parametroEmpresa);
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
