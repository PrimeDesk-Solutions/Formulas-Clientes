package PrimeDesk.relatorios.scf;

import java.time.LocalDate;

import br.com.multiorm.ColumnType;
import br.com.multiorm.criteria.criterion.Criterion;
import br.com.multiorm.criteria.criterion.Criterions;
import br.com.multitec.utils.Utils;
import br.com.multitec.utils.collections.TableMap;
import sam.model.entities.aa.Aac10;
import sam.model.entities.aa.Aac1001;
import sam.model.entities.da.Dab10;
import sam.server.samdev.relatorio.DadosParaDownload;
import sam.server.samdev.relatorio.RelatorioBase;
import sam.server.samdev.utils.Parametro;

public class SCF_LancamentosPorNatureza extends RelatorioBase {
    @Override
    public String getNomeTarefa() {
        return "SCF - Lançamentos Por Natureza";
    }

    @Override
    public Map<String, Object> criarValoresIniciais() {
        Map<String, Object> filtrosDefault = new HashMap<>();
        filtrosDefault.put("numeroInicial", "000000001");
        filtrosDefault.put("numeroFinal", "999999999");
        filtrosDefault.put("impressao", "0");
        return Utils.map("filtros", filtrosDefault);
    }

    @Override
    public DadosParaDownload executar() {
        Integer numDocIni = getInteger("numeroInicial");
        Integer numDocFin = getInteger("numeroFinal");
        List<Long> tipoDoc = getListLong("tipo");
        List<Long> plf = getListLong("plf");
        List<Long> contasCorrentes = getListLong("contaCorrente");
        List<Long> naturezas = getListLong("naturezas");
        List<Long> entidades = getListLong("entidade");
        LocalDate[] dataEmissao = obterPeriodo("dataEmissao");
        Integer impressao = getInteger("impressao");
        List<Long> idsEmpresas = getListLong("empresas");

        List<TableMap> dados = buscarLancamentos(numDocIni, numDocFin, tipoDoc, plf, naturezas, entidades, dataEmissao, idsEmpresas, contasCorrentes);

        if (impressao == 1) return gerarXLSX("SCF_LancamentosPorNatureza_Excel", dados);

        Aac10 empresa = obterEmpresaAtiva();
        params.put("empresa", empresa.getAac10codigo() + "-" + empresa.getAac10na());
        params.put("titulo", "SCF - Lançamentos Por Natureza");

        return gerarPDF("SCF_LancamentosPorNatureza_PDF", dados);
    }

    // Período com apenas uma das datas preenchida: completa a outra ponta, para não dar erro nem ignorar o filtro
    private LocalDate[] obterPeriodo(String filtro) {
        LocalDate[] datas = getIntervaloDatas(filtro);
        if (datas == null || (datas[0] == null && datas[1] == null)) return null;
        if (datas[0] == null) datas[0] = LocalDate.of(1900, 1, 1);
        if (datas[1] == null) datas[1] = LocalDate.of(2999, 12, 31);
        return datas;
    }

    private List<TableMap> buscarLancamentos(Integer numDocIni, Integer numDocFin, List<Long> tipoDoc, List<Long> plf, List<Long> naturezas, List<Long> entidades,
                                             LocalDate[] dataEmissao, List<Long> idsEmpresas, List<Long> contasCorrentes) {
        // Data Inicial - Final
        LocalDate dataIni = null;
        LocalDate dataFin = null;
        if (dataEmissao != null) {
            dataIni = dataEmissao[0];
            dataFin = dataEmissao[1];
        }

        // Sem empresa no filtro, considera somente a empresa ativa
        List<Long> idsGc = idsEmpresas != null && idsEmpresas.size() > 0 ? obterGcPorEmpresa(idsEmpresas, "Da") : null;

        String whereNumDoc = numDocIni != null && numDocFin != null ? "WHERE (abb01num BETWEEN :numDocIni AND :numDocFin OR abb01num IS NULL) " : "WHERE TRUE ";
        String whereGcs = idsGc != null && idsGc.size() > 0 ? "AND dab10gc IN (:idsGc) " : getSamWhere().getWherePadrao("AND", Dab10.class) + " ";
        String whereContas = contasCorrentes != null && contasCorrentes.size() > 0 ? "AND EXISTS (SELECT 1 FROM dab1002 WHERE dab1002lct = dab10id AND dab1002cc IN (:contasCorrentes)) " : "";
        String whereTipoDoc = tipoDoc != null && tipoDoc.size() > 0 ? "AND aah01id IN (:tipoDoc) " : "";
        String wherePlf = plf != null && plf.size() > 0 ? "AND dab10plf IN (:plf) " : "";
        String whereNaturezas = naturezas != null && naturezas.size() > 0 ? "AND abf10id IN (:naturezas) " : "";
        String whereEntidade = entidades != null && entidades.size() > 0 ? "AND abe01id IN (:entidades) " : "";
        String whereDataEmissao = dataIni != null && dataFin != null ? "AND dab10data BETWEEN :dataIni AND :dataFin " : "";

        Parametro parametroNumDocIni = numDocIni != null && numDocFin != null ? Parametro.criar("numDocIni", numDocIni) : null;
        Parametro parametroNumDocFin = numDocIni != null && numDocFin != null ? Parametro.criar("numDocFin", numDocFin) : null;
        Parametro parametroEmpresa = idsGc != null && idsGc.size() > 0 ? Parametro.criar("idsGc", idsGc) : null;
        Parametro parametroContas = contasCorrentes != null && contasCorrentes.size() > 0 ? Parametro.criar("contasCorrentes", contasCorrentes) : null;
        Parametro parametroTipoDoc = tipoDoc != null && tipoDoc.size() > 0 ? Parametro.criar("tipoDoc", tipoDoc) : null;
        Parametro parametroPlf = plf != null && plf.size() > 0 ? Parametro.criar("plf", plf) : null;
        Parametro parametroNatureza = naturezas != null && naturezas.size() > 0 ? Parametro.criar("naturezas", naturezas) : null;
        Parametro parametroEntidade = entidades != null && entidades.size() > 0 ? Parametro.criar("entidades", entidades) : null;
        Parametro parametroDataIni = dataIni != null && dataFin != null ? Parametro.criar("dataIni", dataIni) : null;
        Parametro parametroDataFin = dataIni != null && dataFin != null ? Parametro.criar("dataFin", dataFin) : null;

        String sql = "SELECT dab10id, dab10011id, contas.codcc, contas.nomecc, abf10codigo AS codnatureza, abf10nome AS nomenatureza, " +
                "dab10data AS dtlancamento, abe01codigo AS codent, abe01na AS naent, aah01codigo AS codtipodoc, aah01nome AS descrtipodoc, " +
                "abb01num AS numdoc, abb01parcela AS parcela, abb01quita AS quita, " +
                "CASE WHEN dab10mov = 0 THEN '0-Entrada' ELSE '1-Saída' END AS movimentacao, dab10011valor AS valordoc, dab10valor AS valorpago, abb01data " +
                "FROM dab10 " +
                // Contas em subconsulta (e não JOIN), para o valor não repetir quando o lançamento usa mais de uma conta
                "LEFT JOIN LATERAL (SELECT STRING_AGG(dab01codigo, ', ' ORDER BY dab01codigo) AS codcc, STRING_AGG(dab01nome, ', ' ORDER BY dab01codigo) AS nomecc " +
                "FROM dab1002 INNER JOIN dab01 ON dab01id = dab1002cc " +
                "WHERE dab1002lct = dab10id) AS contas ON TRUE " +
                "LEFT JOIN dab1001 ON dab1001lct = dab10id " +
                "LEFT JOIN dab10011 ON dab10011depto = dab1001id " +
                "LEFT JOIN abf10 ON abf10id = dab10011nat " +
                "LEFT JOIN abb01 ON abb01id = dab10central " +
                "LEFT JOIN abe01 ON abe01id = abb01ent " +
                "LEFT JOIN aah01 ON aah01id = abb01tipo " +
                whereNumDoc +
                whereTipoDoc +
                wherePlf +
                whereNaturezas +
                whereEntidade +
                whereDataEmissao +
                whereGcs +
                whereContas +
                "ORDER BY abf10codigo, abb01data, abb01num, abb01parcela, aah01codigo, dab10id";

        return getAcessoAoBanco().buscarListaDeTableMap(sql, parametroNumDocIni, parametroNumDocFin, parametroEmpresa, parametroContas, parametroTipoDoc,
                parametroPlf, parametroNatureza, parametroEntidade, parametroDataIni, parametroDataFin);
    }

    private List<Long> obterGcPorEmpresa(List<Long> idsEmpresas, String tabela) {
        Criterion whereEmpresa = idsEmpresas != null && idsEmpresas.size() > 0 ? Criterions.in("aac1001empresa", idsEmpresas) : null;
        Criterion whereTabela = tabela != null ? Criterions.eq("aac1001tabela", tabela) : null;

        return getSession().createCriteria(Aac1001.class)
                .addFields("aac1001gc")
                .addWhere(whereEmpresa)
                .addWhere(whereTabela)
                .getList(ColumnType.LONG);
    }
}
//meta-sis-eyJkZXNjciI6IlNDRiAtIExhbsOnYW1lbnRvcyBwb3IgTmF0dXJlemEiLCJ0aXBvIjoicmVsYXRvcmlvIn0=
