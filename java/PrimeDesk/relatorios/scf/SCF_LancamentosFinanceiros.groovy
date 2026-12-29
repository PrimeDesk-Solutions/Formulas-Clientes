package PrimeDesk.relatorios.scf;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;

import br.com.multitec.utils.DateUtils;
import br.com.multitec.utils.Utils;
import br.com.multitec.utils.collections.TableMap;
import sam.core.variaveis.MDate;
import sam.model.entities.da.Dab01;
import sam.model.entities.da.Dab10;
import sam.server.samdev.relatorio.DadosParaDownload;
import sam.server.samdev.relatorio.RelatorioBase;
import sam.server.samdev.utils.Parametro;

public class SCF_LancamentosFinanceiros extends RelatorioBase {
    @Override
    public String getNomeTarefa() {
        return "SCF - Lançamentos";
    }

    @Override
    public Map<String, Object> criarValoresIniciais() {
        Map<String, Object> filtrosDefault = new HashMap<>();
        filtrosDefault.put("periodo", DateUtils.getStartAndEndMonth(MDate.date()));
        filtrosDefault.put("impressao", "0");
        return Utils.map("filtros", filtrosDefault);
    }

    @Override
    public DadosParaDownload executar() {
        List<Long> idsContasCorrentes = getListLong("contaCorrente");
        LocalDate[] dataPeriodo = obterPeriodo("periodo");
        boolean isSaltarPagina = getBoolean("isSaltarPagina");
        Integer impressao = getInteger("impressao");
        Integer movimentacao = getInteger("movimentacao");

        if (dataPeriodo == null) interromper("Necessário informar o período.");

        DateTimeFormatter formatoData = DateTimeFormatter.ofPattern("dd/MM/yyyy");
        params.put("TITULO_RELATORIO", "Lançamentos Financeiros");
        params.put("EMPRESA", getVariaveis().getAac10().getAac10na());
        params.put("PERIODO", "Período: " + dataPeriodo[0].format(formatoData) + " à " + dataPeriodo[1].format(formatoData));

        List<TableMap> dab10s = obterDadosRelatorio(idsContasCorrentes, dataPeriodo);
        List<TableMap> dadosRelatorio = new ArrayList<>();
        Long idContaAtual = null;
        BigDecimal saldoInicial = null;
        BigDecimal saldoAtual = null;

        for (dado in dab10s) {
            Integer mov = dado.getInteger("dab10mov");
            Long idConta = dado.getLong("dab01id");

            // Reinicia o saldo a cada conta corrente
            if (saldoInicial == null || idConta != idContaAtual) {
                saldoInicial = idConta != null ? buscarSaldoAnteriorConta([idConta], dataPeriodo, null) : BigDecimal.ZERO;
                saldoAtual = saldoInicial;
                idContaAtual = idConta;
            }

            dado.put("SALDOINICIAL", saldoInicial);

            // Verifica se é recebimento ou pagamento
            if (mov == 0) {
                dado.put("receber", dado.getBigDecimal_Zero("dab1002valor"));
                dado.put("pagar", BigDecimal.ZERO);
                dado.put("movimentacao", "0-Recebimento");
            } else {
                dado.put("receber", BigDecimal.ZERO);
                dado.put("pagar", dado.getBigDecimal_Zero("dab1002valor"));
                dado.put("movimentacao", "1-Pagamento");
            }

            saldoAtual = (saldoAtual + dado.getBigDecimal_Zero("receber")) - dado.getBigDecimal_Zero("pagar");

            dado.put("dab10valor", dado.getBigDecimal_Zero("dab1002valor"));
            dado.put("SALDO", saldoAtual);

            // O filtro de movimentação é aplicado após o cálculo, para o saldo considerar todos os lançamentos
            boolean exibirLancamento = (movimentacao != 0 && movimentacao != 1) || mov == movimentacao;
            if (exibirLancamento) dadosRelatorio.add(dado);
        }

        if (impressao == 1) return gerarXLSX("SCF_LancamentosFinanceiros", dadosRelatorio);

        return gerarPDF("SCF_LancamentosFinanceiros", dadosRelatorio, "codigoConta", isSaltarPagina);
    }

    // Período com apenas uma das datas preenchida: completa a outra ponta, para não dar erro nem ignorar o filtro
    private LocalDate[] obterPeriodo(String filtro) {
        LocalDate[] datas = getIntervaloDatas(filtro);
        if (datas == null || (datas[0] == null && datas[1] == null)) return null;
        if (datas[0] == null) datas[0] = LocalDate.of(1900, 1, 1);
        if (datas[1] == null) datas[1] = LocalDate.of(2999, 12, 31);
        return datas;
    }

    private BigDecimal buscarSaldoAnteriorConta(List<Long> idsContas, LocalDate[] dtLancamentos, List<Long> idsEmpresas) {
        BigDecimal saldoInicial = buscarSaldoInicial(idsContas, idsEmpresas);

        BigDecimal entradas = obterTotalLancamentos(dtLancamentos, idsContas, 0);
        BigDecimal saidas = obterTotalLancamentos(dtLancamentos, idsContas, 1);

        return (saldoInicial + entradas) - saidas;
    }

    private BigDecimal buscarSaldoInicial(List<Long> idsContas, List<Long> idsEmpresas) {
        String whereContas = idsContas != null && idsContas.size() > 0 ? "AND dab0101cc IN (:idsContas) " : "";
        String whereEmpresa = idsEmpresas != null && idsEmpresas.size() > 0 ? "AND dab01gc IN (:idsEmpresas) " : getSamWhere().getWherePadrao("AND", Dab01.class) + " ";

        Parametro parametroContas = idsContas != null && idsContas.size() > 0 ? Parametro.criar("idsContas", idsContas) : null;
        Parametro parametroEmpresa = idsEmpresas != null && idsEmpresas.size() > 0 ? Parametro.criar("idsEmpresas", idsEmpresas) : null;

        String sql = "SELECT COALESCE(SUM(dab0101saldo), 0) " +
                "FROM dab01 " +
                "INNER JOIN dab0101 ON dab0101cc = dab01id " +
                "WHERE dab0101mes = 0 AND dab0101ano = 0 " +
                whereContas +
                whereEmpresa;

        return getAcessoAoBanco().obterBigDecimal(sql, parametroContas, parametroEmpresa);
    }

    private BigDecimal obterTotalLancamentos(LocalDate[] dtLancamentos, List<Long> idsContas, Integer mov) {
        String whereContas = idsContas != null && idsContas.size() > 0 ? "AND dab1002cc IN (:idsContas) " : "";

        Parametro parametroContas = idsContas != null && idsContas.size() > 0 ? Parametro.criar("idsContas", idsContas) : null;
        Parametro parametroMov = Parametro.criar("mov", mov);
        Parametro parametroDtInicial = Parametro.criar("dtInicial", dtLancamentos[0]);

        String sql = "SELECT COALESCE(SUM(dab1002valor), 0) " +
                "FROM dab10 " +
                "INNER JOIN dab1002 ON dab1002lct = dab10id " +
                "WHERE dab10mov = :mov " +
                "AND dab10data < :dtInicial " +
                whereContas;

        return getAcessoAoBanco().obterBigDecimal(sql, parametroContas, parametroMov, parametroDtInicial);
    }

    private List<TableMap> obterDadosRelatorio(List<Long> idsContasCorrentes, LocalDate[] dataPeriodo) {
        String wherePeriodoData = dataPeriodo != null ? "AND dab10data BETWEEN :dtInicial AND :dtFinal " : "";
        String whereContasCorrentes = idsContasCorrentes != null && idsContasCorrentes.size() > 0 ? "AND dab01id IN (:idsContasCorrentes) " : "";

        Parametro parametroDtInicial = dataPeriodo != null ? Parametro.criar("dtInicial", dataPeriodo[0]) : null;
        Parametro parametroDtFinal = dataPeriodo != null ? Parametro.criar("dtFinal", dataPeriodo[1]) : null;
        Parametro parametroContasCorrentes = idsContasCorrentes != null && idsContasCorrentes.size() > 0 ? Parametro.criar("idsContasCorrentes", idsContasCorrentes) : null;

        String sql = "SELECT abb01num, dab01id, dab01codigo, dab01nome, dab10id, dab10data, " +
                "dab10cc, dab10mov, dab10historico, dab1002valor " +
                "FROM dab10 " +
                "LEFT JOIN abb01 ON abb01id = dab10central " +
                "INNER JOIN dab1002 ON dab1002lct = dab10id " +
                "LEFT JOIN dab01 ON dab01id = dab1002cc " +
                "WHERE TRUE " + getSamWhere().getWherePadrao("AND", Dab10.class) + " " +
                wherePeriodoData +
                whereContasCorrentes +
                "ORDER BY dab01codigo NULLS LAST, dab01id, dab10data, dab10id";

        return getAcessoAoBanco().buscarListaDeTableMap(sql, parametroDtInicial, parametroDtFinal, parametroContasCorrentes);
    }
}
//meta-sis-eyJkZXNjciI6IlNDRiAtIExhbsOnYW1lbnRvcyBGaW5hbmNlaXJvcyIsInRpcG8iOiJyZWxhdG9yaW8ifQ==
