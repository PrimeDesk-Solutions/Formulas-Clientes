package PrimeDesk.relatorios.scf;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;

import br.com.multiorm.ColumnType;
import br.com.multiorm.criteria.criterion.Criterions;
import br.com.multiorm.criteria.fields.Fields;
import br.com.multiorm.criteria.join.Joins;
import br.com.multitec.utils.DateUtils;
import br.com.multitec.utils.Utils;
import br.com.multitec.utils.collections.TableMap;
import sam.model.entities.da.Dab01;
import sam.model.entities.da.Dab0101;
import sam.model.entities.da.Dab10;
import sam.server.samdev.relatorio.DadosParaDownload;
import sam.server.samdev.relatorio.RelatorioBase;
import sam.server.samdev.utils.Parametro;

public class SCF_Resumo_Saldos_Conta_Corrente extends RelatorioBase {
    @Override
    public String getNomeTarefa() {
        return "SCF - Resumo de Conta Corrente";
    }

    @Override
    public Map<String, Object> criarValoresIniciais() {
        String mesAtual = LocalDate.now().format(DateTimeFormatter.ofPattern("MM/yyyy"));

        Map<String, Object> filtrosDefault = new HashMap<>();
        filtrosDefault.put("dtIni", mesAtual);
        filtrosDefault.put("dtFim", mesAtual);
        filtrosDefault.put("isContaInativa", false);
        return Utils.map("filtros", filtrosDefault);
    }

    @Override
    public DadosParaDownload executar() {
        List<TableMap> dados = new ArrayList<>();

        List<Long> idsContasCorrentes = getListLong("contaCorrente");
        if (!getString("dtIni") || !getString("dtFim")) interromper("Necessário informar o mês inicial e o mês final.");
        LocalDate dtIni = DateUtils.parseDate("01/" + getString("dtIni"));
        LocalDate dtFim = DateUtils.getStartAndEndMonth(DateUtils.parseDate("01/" + getString("dtFim")))[1];
        boolean exibirContasInativas = getBoolean("isContaInativa");

        DateTimeFormatter formatoMesAno = DateTimeFormatter.ofPattern("MM/yyyy");
        params.put("TITULO_RELATORIO", "Resumo de Conta Corrente");
        params.put("EMPRESA", getVariaveis().getAac10().getAac10na());
        params.put("PERIODO", "Período: " + dtIni.format(formatoMesAno) + " à " + dtFim.format(formatoMesAno));

        List<TableMap> dab01s = obterDadosRelatorio(idsContasCorrentes, exibirContasInativas);
        for (TableMap dab01 : dab01s) {
            Long idConta = dab01.getLong("dab01id");

            TableMap tm = new TableMap();
            tm.put("dab10id", dab01.getLong("dab10id"));
            tm.put("dab01codigo", dab01.getString("dab01codigo"));
            tm.put("dab01nome", dab01.getString("dab01nome"));

            BigDecimal valorSaldo = buscarSaldoAnterior(idConta, dtIni);
            if (valorSaldo == null) {
                valorSaldo = buscarSaldoInicial(idConta);
            }
            tm.put("anterior", valorSaldo);

            BigDecimal entrada = buscarTotalEntradaSaida(idConta, dtIni, dtFim, Dab10.MOV_ENTRADA);
            tm.put("entrada", entrada);

            BigDecimal saida = buscarTotalEntradaSaida(idConta, dtIni, dtFim, Dab10.MOV_SAIDA);
            tm.put("saida", saida);

            tm.put("atual", valorSaldo.add(entrada).subtract(saida));

            dados.add(tm);
        }

        return gerarPDF("SCF_ResumoSaldosContaCorrente", dados);
    }

    private BigDecimal buscarTotalEntradaSaida(Long idConta, LocalDate dataInicial, LocalDate dataFinal, Integer mov) {
        BigDecimal valorSaldo = getSession().createCriteria(Dab10.class)
                .addFields("SUM(dab1002valor) AS dab1002valor")
                .addJoin(Joins.join("dab1002", "dab1002lct = dab10id"))
                .addJoin(Joins.join("dab01", "dab01id = dab1002cc").left(false).alias("dab01"))
                .addWhere(getSamWhere().getCritPadrao(Dab10.class))
                .addWhere(Criterions.eq("dab10mov", mov))
                .addWhere(Criterions.eq("dab1002cc", idConta))
                .addWhere(Criterions.ge("dab10data", dataInicial))
                .addWhere(Criterions.le("dab10data", dataFinal))
                .setGroupBy(" GROUP BY dab10.dab10mov, dab01.dab01codigo, dab01.dab01nome")
                .setOrder(" dab01.dab01codigo")
                .get(ColumnType.BIG_DECIMAL);

        return valorSaldo == null ? BigDecimal.ZERO : valorSaldo;
    }

    private BigDecimal buscarSaldoInicial(Long idConta) {
        BigDecimal valorSaldo = getSession().createCriteria(Dab0101.class)
                .addFields("dab0101saldo")
                .addJoin(Joins.join("dab0101cc").left(false).alias("dab01"))
                .addWhere(Criterions.eq("dab0101mes", 0))
                .addWhere(Criterions.eq("dab0101ano", 0))
                .addWhere(Criterions.eq("dab01id", idConta))
                .addWhere(getSamWhere().getCritPadrao(Dab01.class))
                .setMaxResults(1)
                .setOrder("dab01.dab01codigo")
                .get(ColumnType.BIG_DECIMAL);

        return valorSaldo == null ? BigDecimal.ZERO : valorSaldo;
    }

    private BigDecimal buscarSaldoAnterior(Long idConta, LocalDate data) {
        String field = Fields.numMeses("dab0101mes", "dab0101ano").toString();
        int numMeses = data != null ? (data.getYear() * 12) + data.getMonthValue() : 1;

        return getSession().createCriteria(Dab0101.class)
                .addFields("dab0101saldo")
                .addJoin(Joins.join("dab0101cc").left(false).alias("dab01"))
                .addWhere(Criterions.lt(field, numMeses))
                .addWhere(Criterions.ne("dab0101mes", 0))
                .addWhere(Criterions.ne("dab0101ano", 0))
                .addWhere(Criterions.eq("dab01id", idConta))
                .addWhere(getSamWhere().getCritPadrao(Dab01.class))
                .setMaxResults(1)
                .setOrder(field + " DESC")
                .get(ColumnType.BIG_DECIMAL);
    }

    private List<TableMap> obterDadosRelatorio(List<Long> idsContasCorrentes, boolean exibirContasInativas) {
        String whereContasCorrentes = idsContasCorrentes != null && idsContasCorrentes.size() > 0 ? "AND dab01id IN (:idsContasCorrentes) " : "";
        String whereSomenteContaAtiva = !exibirContasInativas ? "AND dab01di IS NULL " : "";

        Parametro parametroContasCorrentes = idsContasCorrentes != null && idsContasCorrentes.size() > 0 ? Parametro.criar("idsContasCorrentes", idsContasCorrentes) : null;

        String sql = "SELECT dab01codigo, dab01nome, dab01id " +
                "FROM dab01 " +
                getSamWhere().getWherePadrao("WHERE", Dab01.class) + " " +
                whereContasCorrentes +
                whereSomenteContaAtiva +
                "GROUP BY dab01codigo, dab01nome, dab01id " +
                "ORDER BY dab01codigo";

        return getAcessoAoBanco().buscarListaDeTableMap(sql, parametroContasCorrentes);
    }
}
//meta-sis-eyJkZXNjciI6IlNDRiAtIFJlc3VtbyBkZSBDb250YSBDb3JyZW50ZSIsInRpcG8iOiJyZWxhdG9yaW8ifQ==
