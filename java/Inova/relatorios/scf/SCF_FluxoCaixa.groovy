package Inova.relatorios.scf

import java.lang.reflect.Parameter
import java.time.LocalDate
import java.time.format.DateTimeFormatter

import br.com.multiorm.ColumnType
import br.com.multiorm.criteria.criterion.Criterion
import br.com.multiorm.criteria.criterion.Criterions
import br.com.multiorm.criteria.fields.Fields
import br.com.multiorm.criteria.join.Joins
import br.com.multitec.utils.Utils
import br.com.multitec.utils.collections.TableMap
import sam.model.entities.aa.Aac1001
import sam.model.entities.da.Daa01
import sam.model.entities.da.Dab01
import sam.model.entities.da.Dab0101

import sam.server.samdev.utils.Parametro
import br.com.multitec.utils.DateUtils;
import br.com.multitec.utils.StringUtils
import sam.server.samdev.relatorio.RelatorioBase;
import sam.server.samdev.relatorio.DadosParaDownload;
import java.util.Map;
import java.util.HashMap;

class SCF_FluxoCaixa extends RelatorioBase {
    @Override
    public String getNomeTarefa() {
        return "SCF - Fluxo de Caixa";
    }
    @Override
    public Map<String, Object> criarValoresIniciais() {
        Map<String, Object> filtrosDefault = new HashMap<String, Object>();
        LocalDate[] datas = DateUtils.getStartAndEndMonth(LocalDate.now());
        filtrosDefault.put("exportar","0");
        return Utils.map("filtros", filtrosDefault);
    }
    @Override
    public DadosParaDownload executar() {
        Integer exportar = getInteger("exportar");
        List<Long> idEmps = getListLong("emps");
        List<Long> idCcs = getListLong("ccs");
        List<Long> idEnts = getListLong("ents");
        LocalDate[] periodo = getIntervaloDatas("periodo");
        def saldoIni = get("saldoIni");
        saldoIni = saldoIni != null ? new BigDecimal(saldoIni.toString().replace(",", ".")) : null;
        boolean sintetico = get("sintetico");

        adicionarParametro("TITULO_RELATORIO", "Fluxo de Caixa");
        adicionarParametro("EMPRESA", getVariaveis().getAac10().getAac10na());
        adicionarParametro("IMPRIMIR_SALDOINICIAL", true);
        adicionarParametro("SINTETICO", sintetico);

        if (periodo != null) {
            adicionarParametro("PERIODO", "Período Vencimento: " + periodo[0].format(DateTimeFormatter.ofPattern("dd/MM/yyyy")).toString() + " à " + periodo[1].format(DateTimeFormatter.ofPattern("dd/MM/yyyy")).toString());
        }

        List<TableMap> dados = buscarDadosRelatorio(idEmps, idCcs, idEnts, periodo, saldoIni);

        if(exportar == 0 && !sintetico){
            return gerarPDF("SCF_FluxoCaixa", dados);
        }else if(exportar == 0 && sintetico){
            return gerarPDF("SCF_FluxoCaixaSinteticoN", dados);
        }else if(exportar == 1 && !sintetico) {
            return gerarXLSX("SCF_FluxoCaixa", dados);
        }else {
            return gerarXLSX("SCF_FluxoCaixaSintetico", dados);
        }
    }

    private List<TableMap> buscarDadosRelatorio(List<Long> idEmps, List<Long> idCcs, List<Long> idEnts, LocalDate[] periodo, BigDecimal saldoIni) {
        def dados = new ArrayList<TableMap>();

        def lctos = buscarLancamentosContas(idEmps, idCcs, idEnts, periodo);

        BigDecimal saldoInicial = saldoIni ?:somarSaldoDasContasCorrentes(idCcs,idEmps);

        BigDecimal saldoAtual = saldoInicial;

        for(lcto in lctos) {

            TableMap tm = new TableMap();

            lcto.put("saldoInicial", saldoInicial);

            lcto.put("vencimento", lcto.get("daa01dtVctoR"));

            String rp = lcto.getInteger("previsao") == 0 ? "R" : "P";
            lcto.put("rp", rp);

            if(lcto.getInteger("daa01rp") == 1) {
                lcto.put("pagar", lcto.getBigDecimal_Zero("daa01valor"));
                lcto.put("receber", 0);
            }else {
                lcto.put("pagar", 0);
                lcto.put("receber", lcto.getBigDecimal_Zero("daa01valor"));
            }

            saldoAtual = (saldoAtual + lcto.getBigDecimal_Zero("receber")) - lcto.getBigDecimal_Zero("pagar");
            lcto.put("saldoAtual", saldoAtual);

            dados.add(lcto);
        }

        return dados;
    }

    private List<TableMap> buscarLancamentosContas(List<Long> idEmps, List<Long> idCcs, List<Long> idEnts, LocalDate[] periodo) {
        //List<Long> idsGc = obterGCbyEmpresa(idEmps, "Da");

        //def whereGcs = idsGc != null && idsGc.size() > 0 ? " AND aac01id IN (:idEmprs)" : getSamWhere().getWherePadrao(" AND ", Daa01.class);
        String whereEG = idEmps!= null && idEmps.size() > 0 ? " AND aac10.aac10id IN (:idEmprs)" : " AND Daa01eg = " + getVariaveis().getAac10().getAac10id();
        String whereEnt = idEnts != null && idEnts.size() > 0 ? " AND abb01ent IN (:idEnts) " : "";
        String whereVen = periodo != null ? " AND daa01dtVctoR BETWEEN :dtIni AND :dtFin " : "";

        String sql = " SELECT daa01dtVctoR, abe01codigo as codEntidade, abe01na as naEntidade, abb01num, aah01codigo, aah01nome, "+
                "daa01previsao, daa01rp, daa01valor, abb01parcela as parcela, abb01data as dtEmissao, daa01previsao as previsao " +
                " FROM Daa01 " +
                " INNER JOIN Abb01 ON abb01id = daa01central " +
                " INNER JOIN Aah01 ON aah01id = abb01tipo " +
                " INNER JOIN Aac01 ON aac01id = daa01gc "+
                " INNER JOIN aac10 as aac10 ON daa01eg = aac10id" +
                " LEFT JOIN Abe01 ON abe01id = abb01ent " +
                " WHERE TRUE " + whereEG + whereEnt + whereVen +
                " AND daa01dtPgto IS NULL "+
                " ORDER BY daa01dtVctoR,daa01id";


        Parametro parametroEmpresa = idEmps != null && idEmps.size() > 0 ? criarParametroSql("idEmprs", idEmps) : criarParametroSql("idEmprs", idsGc);
        Parametro parametroCC = idCcs != null && idCcs.size() > 0 ? criarParametroSql("idCcs", idCcs) : null;
        Parametro parametroEnt = idEnts != null && idEnts.size() > 0 ? criarParametroSql("idEnts", idEnts) : null;
        Parametro parametroPeriodoIni = periodo != null ? criarParametroSql("dtIni", periodo[0]) : null;
        Parametro parametroPeriodoFin = periodo != null ? criarParametroSql("dtFin", periodo[1]) : null;

        return getAcessoAoBanco().buscarListaDeTableMap(sql, parametroEmpresa, parametroCC, parametroEnt, parametroPeriodoIni, parametroPeriodoFin);
    }

    private BigDecimal buscarSaldoPorContaCorrentes(Long idcontaCorrente, List<Long> idEmps) {
        List<Long> idsGc = obterGCbyEmpresa(idEmps, "Da");

        def whereCcs = " AND dab0101cc IN (:idcontaCorrente) ";
        Integer maiorAno = buscarMaiorAnoContaCorrente(idcontaCorrente);
        def whereGcs = idsGc != null && idsGc.size() > 0 ? " AND dab01gc in (:idEmprs)" : getSamWhere().getWherePadrao(" AND ", Daa01.class);
        def whereAno = " AND dab0101ano = (SELECT MAX(dab0101ano) FROM Dab0101 WHERE TRUE " + whereCcs + ") ";
        def whereMes = " AND dab0101mes = (SELECT MAX(dab0101mes) FROM Dab0101 WHERE TRUE " + whereCcs + " AND dab0101ano = :maiorAno) ";

        def sql = " SELECT SUM(dab0101saldo) FROM Dab0101 " +
                " INNER JOIN Dab01 ON dab01id = dab0101cc " +
                " WHERE TRUE " +
                whereAno +
                whereMes +
                whereCcs +
                whereGcs;

        def p1 = idcontaCorrente != null ? criarParametroSql("idcontaCorrente", idcontaCorrente) : null;
        def p2 = idEmps != null && idEmps.size() > 0 ? criarParametroSql("idEmprs", idEmps) : criarParametroSql("idEmprs", idsGc);
        def p3 = Parametro.criar("maiorAno", maiorAno);

        return getAcessoAoBanco().obterBigDecimal(sql, p1,p2, p3);
    }
    private Integer buscarMaiorAnoContaCorrente(Long idCc){
        String sql = "SELECT MAX(dab0101ano) FROM Dab0101 WHERE dab0101cc = :idContaCorrente";

        return getAcessoAoBanco().obterInteger(sql, Parametro.criar("idContaCorrente", idCc));
    }

    private BigDecimal somarSaldoDasContasCorrentes(List<Long> idsContasCorrentes, List<Long> idEmps ){
        BigDecimal saldoTotal = 0;

        for(id in idsContasCorrentes){
            BigDecimal saldoConta = buscarSaldoPorContaCorrentes(id, idEmps);

            saldoTotal = saldoTotal + saldoConta
        }

        return saldoTotal
    }

    public List<Long> obterGCbyEmpresa(List<Long> empresa, String tabela) {
        Criterion whereEmpresa = empresa != null && empresa.size() > 0 ? Criterions.in("aac1001empresa", empresa) : Criterions.eq("aac1001empresa", obterEmpresaAtiva().getAac10id());
        Criterion whereTabela = tabela != null ? Criterions.eq("aac1001tabela", tabela) : null;

        return getSession().createCriteria(Aac1001.class)
                .addFields("aac1001gc")
                .addWhere(whereEmpresa)
                .addWhere(whereTabela)
                .getList(ColumnType.LONG);
    }
}
//meta-sis-eyJkZXNjciI6IlNDRiAtIEZsdXhvIGRlIENhaXhhIiwidGlwbyI6InJlbGF0b3JpbyJ9