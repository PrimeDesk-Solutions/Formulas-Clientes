package Silcon.relatorios.scf;

import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;

import br.com.multitec.utils.Utils;
import br.com.multitec.utils.collections.TableMap;
import sam.model.entities.da.Daa01;
import sam.server.samdev.relatorio.DadosParaDownload;
import sam.server.samdev.relatorio.RelatorioBase;
import sam.server.samdev.utils.Parametro;

public class SCF_Documentos extends RelatorioBase {
    @Override
    public String getNomeTarefa() {
        return "SCF - Documentos";
    }

    @Override
    public Map<String, Object> criarValoresIniciais() {
        Map<String, Object> filtrosDefault = new HashMap<>();
        filtrosDefault.put("classe", "0");
        filtrosDefault.put("tp", "0");
        filtrosDefault.put("opc", "2");
        filtrosDefault.put("opcVcto", "0");
        filtrosDefault.put("numeroInicial", "000000000");
        filtrosDefault.put("numeroFinal", "999999999");
        filtrosDefault.put("exportar", "0");
        filtrosDefault.put("tipoData", "0");
        filtrosDefault.put("agrupamento", "D");
        filtrosDefault.put("ordem", "0");
        return Utils.map("filtros", filtrosDefault);
    }

    @Override
    public DadosParaDownload executar() {
        List<Long> idsEmpresas = getListLong("Emprs");
        Integer classe = getInteger("classe");
        Integer opc = getInteger("opc");
        Integer exportar = getInteger("exportar");
        List<Long> documentos = getListLong("documento");
        Integer ordem = getInteger("ordem");
        Integer numeroInicial = getInteger("numeroInicial");
        Integer numeroFinal = getInteger("numeroFinal");
        List<Long> entidades = getListLong("entidade");
        List<Long> representantes = getListLong("representante");
        List<Long> departamentos = getListLong("departamento");
        List<Long> naturezas = getListLong("naturezas");
        LocalDate[] dataVenc = obterPeriodo("dataVenc");
        Integer opcVcto = getInteger("opcVcto");
        LocalDate[] dataEmissao = obterPeriodo("dataEmissao");
        LocalDate[] dataLancamento = obterPeriodo("dataLancamento");
        Integer tipoData = getInteger("tipoData");
        LocalDate[] dataPagBaixa = obterPeriodo("dataPagBaixa");
        List<Long> portadores = getListLong("portador");
        List<Long> operacoes = getListLong("oper");
        boolean sintetico = getBoolean("sintetico");
        String agrupamento = get("agrupamento");

        params.put("TIPOCLASSE", buscarTipoClasse(classe));
        params.put("EMPRESA", getVariaveis().getAac10().getAac10na());
        params.put("OPCVCTO", opcVcto);
        params.put("SINTETICO", sintetico);

        if (isIntervaloPreenchido(dataVenc)) params.put("PERIODO", formatarPeriodo(dataVenc));
        if (isIntervaloPreenchido(dataEmissao)) params.put("PERIODO", formatarPeriodo(dataEmissao));
        if (isIntervaloPreenchido(dataPagBaixa)) params.put("PERIODO", formatarPeriodo(dataPagBaixa));

        List<TableMap> dados = obterDadosRelatorio(idsEmpresas, classe, documentos, numeroInicial, numeroFinal, entidades, representantes, departamentos, naturezas,
                dataVenc, opcVcto, dataEmissao, tipoData, dataPagBaixa, agrupamento, portadores, operacoes, ordem, opc, dataLancamento);

        LocalDate dtAtual = LocalDate.now();
        for (TableMap tm : dados) {
            LocalDate dtVctoN = tm.getDate("daa01dtVctoN");
            Integer dias = dtVctoN != null ? ChronoUnit.DAYS.between(dtAtual, dtVctoN) : 0;
            BigDecimal juros = tm.getBigDecimal_Zero("juros");
            LocalDate dtBaixa = tm.getDate("dtBaixa");

            if (dtBaixa == null) {
                tm.put("dias", dias);
                // Juros por dia de atraso (dias fica negativo quando o documento está vencido)
                tm.put("jme", dias < 0 ? juros.multiply(new BigDecimal(-dias)).setScale(2, RoundingMode.HALF_UP) : BigDecimal.ZERO);
            }

            TableMap daa01Json = tm.getTableMap("daa01json");
            if (daa01Json != null) {
                // Não sobrepõe os campos da consulta (juros e desconto dos quitados vêm dos campos Q)
                for (campo in daa01Json.keySet()) {
                    if (!tm.containsKey(campo)) tm.put(campo, daa01Json.get(campo));
                }
            }
        }

        if (agrupamento == "D" && exportar == 0) {
            params.put("TITULO_RELATORIO", "Documentos por Departamentos");
            return gerarPDF("SCF_Documentos_R1(PDF)", dados);
        }
        if (agrupamento == "D" && exportar == 1) {
            params.put("TITULO_RELATORIO", "Documentos por Departamentos");
            return gerarXLSX("SCF_Documentos_R1(Excel)", dados);
        }
        if (agrupamento == "N" && exportar == 0) {
            params.put("TITULO_RELATORIO", "Documentos por Naturezas e Departamentos");
            return gerarPDF("SCF_Documentos_R2(PDF)", dados);
        }
        if (agrupamento == "N" && exportar == 1) {
            params.put("TITULO_RELATORIO", "Documentos por Naturezas e Departamentos");
            return gerarXLSX("SCF_Documentos_R2(Excel)", dados);
        }
        if (agrupamento == "Nu" && exportar == 0) {
            params.put("TITULO_RELATORIO", "Documentos por Número");
            return gerarPDF("SCF_Documentos_R3(PDF)", dados);
        }
        if (agrupamento == "Nu" && exportar == 1) {
            params.put("TITULO_RELATORIO", "Documentos por Número");
            return gerarXLSX("SCF_Documentos_R3(Excel)", dados);
        }
        if (agrupamento == "E" && exportar == 0) {
            params.put("TITULO_RELATORIO", "Documentos por Entidades");
            return gerarPDF("SCF_Documentos_R4(PDF)", dados);
        }
        if (agrupamento == "E" && exportar == 1) {
            params.put("TITULO_RELATORIO", "Documentos por Entidades");
            return gerarXLSX("SCF_Documentos_R4(Excel)", dados);
        }
        if (agrupamento == "T" && exportar == 0) {
            params.put("TITULO_RELATORIO", "Documentos por Tipos de Documentos");
            return gerarPDF("SCF_Documentos_R5(PDF)", dados);
        }
        if (agrupamento == "T" && exportar == 1) {
            params.put("TITULO_RELATORIO", "Documentos por Tipos de Documentos");
            return gerarXLSX("SCF_Documentos_R5(Excel)", dados);
        }
        if (agrupamento == "V" && exportar == 0) {
            params.put("TITULO_RELATORIO", "Documentos por Vencimento Nominal");
            return gerarPDF("SCF_Documentos_R6(PDF)", dados);
        }
        if (agrupamento == "V" && exportar == 1) {
            params.put("TITULO_RELATORIO", "Documentos por Vencimento Nominal");
            return gerarXLSX("SCF_Documentos_R6(Excel)", dados);
        }
        if (agrupamento == "R" && exportar == 0) {
            params.put("TITULO_RELATORIO", "Documentos por Representantes");
            return gerarPDF("SCF_Documentos_R7(PDF)", dados);
        }
        if (agrupamento == "R" && exportar == 1) {
            params.put("TITULO_RELATORIO", "Documentos por Representantes");
            return gerarXLSX("SCF_Documentos_R7(Excel)", dados);
        }
        if (agrupamento == "NE" && exportar == 0) {
            params.put("TITULO_RELATORIO", "Documentos por Natureza e Entidade");
            return gerarPDF("SCF_Documentos_R8(PDF)", dados);
        }
        if (agrupamento == "NE" && exportar == 1) {
            params.put("TITULO_RELATORIO", "Documentos por Natureza e Entidade");
            return gerarXLSX("SCF_Documentos_R8(Excel)", dados);
        }
        if (agrupamento == "DE" && exportar == 0) {
            params.put("TITULO_RELATORIO", "Documentos por Departamento e Entidade");
            return gerarPDF("SCF_Documentos_R9(PDF)", dados);
        }
        if (agrupamento == "DE" && exportar == 1) {
            params.put("TITULO_RELATORIO", "Documentos por Departamento e Entidade");
            return gerarXLSX("SCF_Documentos_R9(Excel)", dados);
        }
        if (agrupamento == "DN" && exportar == 0) {
            params.put("TITULO_RELATORIO", "Documentos por Departamento e Natureza");
            return gerarPDF("SCF_Documentos_R10(PDF)", dados);
        }
        if (agrupamento == "DN" && exportar == 1) {
            params.put("TITULO_RELATORIO", "Documentos por Departamento e Natureza");
            return gerarXLSX("SCF_Documentos_R10(Excel)", dados);
        }

        return null;
    }

    // Período com apenas uma das datas preenchida: completa a outra ponta, para não dar erro nem ignorar o filtro
    private LocalDate[] obterPeriodo(String filtro) {
        LocalDate[] datas = getIntervaloDatas(filtro);
        if (datas == null || (datas[0] == null && datas[1] == null)) return null;
        if (datas[0] == null) datas[0] = LocalDate.of(1900, 1, 1);
        if (datas[1] == null) datas[1] = LocalDate.of(2999, 12, 31);
        return datas;
    }

    private List<TableMap> obterDadosRelatorio(List<Long> idsEmpresas, Integer classe, List<Long> documentos, Integer numeroInicial, Integer numeroFinal,
                                               List<Long> entidades, List<Long> representantes, List<Long> departamentos, List<Long> naturezas,
                                               LocalDate[] dataVenc, Integer opcVcto, LocalDate[] dataEmissao, Integer tipoData, LocalDate[] dataPagBaixa,
                                               String agrupamento, List<Long> portadores, List<Long> operacoes, Integer ordem, Integer opc, LocalDate[] dataLancamento) {
        boolean agrupaDeptoNatureza = agrupamento == "D" || agrupamento == "N" || agrupamento == "NE" || agrupamento == "DN";

        // Em Departamento/Entidade usa o valor rateado do departamento, para não repetir o valor cheio do documento
        String valorDocumento = agrupaDeptoNatureza ? "COALESCE(daa01011.daa01011valor, daa01.daa01valor)" :
                agrupamento == "DE" ? "COALESCE(daa0101.daa0101valor, daa01.daa01valor)" : "daa01valor";

        String orderSeq = ordem == 0 ? "abb01.abb01num" : ordem == 1 ? (opcVcto == 0 ? "daa01.daa01dtvcton" : "daa01.daa01dtvctor") : ordem == 2 ? "abe01.abe01codigo" : "";
        if (ordem == 3) {
            orderSeq = valorDocumento;
        }

        String orderGrupo = agrupamento == "D" ? "abb11.abb11codigo ASC" :
                agrupamento == "N" ? "abf10.abf10codigo ASC, abb11.abb11codigo ASC" :
                agrupamento == "Nu" ? "" :
                agrupamento == "E" ? "abe01.abe01nome, abe01.abe01codigo" :
                agrupamento == "T" ? "aah01.aah01codigo ASC" :
                agrupamento == "V" ? "daa01.daa01dtvcton ASC" :
                agrupamento == "R" ? "abe01rep.abe01codigo ASC" :
                agrupamento == "NE" ? "abf10.abf10nome, abe01.abe01na" :
                agrupamento == "DE" ? "abb11.abb11codigo, abb11.abb11nome, abe01.abe01na, abe01.abe01codigo" :
                agrupamento == "DN" ? "abb11.abb11codigo, abb11.abb11nome, abf10.abf10nome, abe01.abe01na" : "";

        List<String> camposOrdem = [orderGrupo, orderSeq, "abb01.abb01parcela", "daa01id"].findAll { it != null && it != "" };
        String orderBy = camposOrdem.size() > 0 ? "ORDER BY " + camposOrdem.join(", ") : "";

        String whereReceberRecebidos = classe == 0 || classe == 1 || classe == 4 ? "AND daa01.daa01rp = " + Daa01.RP_RECEBER + " " : "AND daa01.daa01rp = " + Daa01.RP_PAGAR + " ";
        String whereReceberPagar = classe == 0 || classe == 2 ? "AND daa01.daa01dtbaixa IS NULL " : "";
        String whereRecebidosPagos = classe == 1 || classe == 3 ? "AND daa01.daa01dtbaixa IS NOT NULL " : "";

        boolean filtraNumero = numeroInicial != null && numeroFinal != null;
        boolean filtraVencimento = isIntervaloPreenchido(dataVenc);
        boolean filtraLancamento = isIntervaloPreenchido(dataLancamento);
        boolean filtraEmissao = isIntervaloPreenchido(dataEmissao);
        boolean filtraPagBaixa = isIntervaloPreenchido(dataPagBaixa);
        String campoVencimento = opcVcto == 0 ? "daa01.daa01dtvcton" : "daa01.daa01dtvctor";
        String campoPagBaixa = tipoData == 0 ? "daa01.daa01dtpgto" : "daa01.daa01dtbaixa";

        String whereIdEmpresa = idsEmpresas != null && idsEmpresas.size() > 0 ? "WHERE daa01eg IN (:idsEmpresas) " : "WHERE TRUE "; // Sem empresa no filtro, traz todas
        String whereOpc = opc != null && opc != 2 ? "AND daa01previsao IN (:opc) " : "";
        String whereNum = filtraNumero ? "AND abb01num BETWEEN :numeroInicial AND :numeroFinal " : "";
        String whereDepartamento = departamentos != null && departamentos.size() > 0 ? "AND abb11.abb11id IN (:idsDepartamentos) " : "";
        String whereDocumento = documentos != null && documentos.size() > 0 ? "AND aah01.aah01id IN (:idsDocumentos) " : "";
        String whereNatureza = naturezas != null && naturezas.size() > 0 ? "AND abf10.abf10id IN (:idsNaturezas) " : "";
        String whereEntidade = entidades != null && entidades.size() > 0 ? "AND abe01.abe01id IN (:idsEntidades) " : "";
        String whereRepresentante = representantes != null && representantes.size() > 0 ? "AND daa01rep0 IN (:idsRepresentantes) " : "";
        String whereVencimento = filtraVencimento ? "AND " + campoVencimento + " BETWEEN :dtVencIni AND :dtVencFin " : "";
        String whereLancamento = filtraLancamento ? "AND daa01dtlcto BETWEEN :dtLctoIni AND :dtLctoFin " : "";
        String whereEmissao = filtraEmissao ? "AND abb01.abb01data BETWEEN :dtEmissaoIni AND :dtEmissaoFin " : "";
        String wherePortador = portadores != null && portadores.size() > 0 ? "AND abf15.abf15id IN (:idsPortadores) " : "";
        String whereOperacao = operacoes != null && operacoes.size() > 0 ? "AND abf16.abf16id IN (:idsOperacoes) " : "";
        String whereDataPagBaixa = filtraPagBaixa ? "AND " + campoPagBaixa + " BETWEEN :dtPagBaixaIni AND :dtPagBaixaFin " : "";

        String campoJuros;
        String campoJme;
        if (classe == 0 || classe == 2) { // Receber ou A pagar
            campoJuros = "CAST(daa01json ->> 'juros' AS NUMERIC(18,6)) AS juros, ";
            campoJme = "COALESCE(CAST(daa01json ->> 'juros' AS NUMERIC(18,6)), 0) + COALESCE(CAST(daa01json ->> 'multa' AS NUMERIC(18,6)), 0) + COALESCE(CAST(daa01json ->> 'encargos' AS NUMERIC(18,6)), 0) AS jme, ";
        } else if (classe == 1 || classe == 3) { // Recebidos ou pagos
            campoJuros = "CAST(daa01json ->> 'jurosq' AS NUMERIC(18,6)) AS juros, ";
            campoJme = "COALESCE(CAST(daa01json ->> 'jurosq' AS NUMERIC(18,6)), 0) + COALESCE(CAST(daa01json ->> 'multaq' AS NUMERIC(18,6)), 0) + COALESCE(CAST(daa01json ->> 'encargosq' AS NUMERIC(18,6)), 0) AS jme, ";
        } else { // Receber/Recebidos ou A pagar/pagos
            campoJuros = "CASE WHEN daa01.daa01dtbaixa IS NULL THEN CAST(daa01json ->> 'juros' AS NUMERIC(18,6)) ELSE CAST(daa01json ->> 'jurosq' AS NUMERIC(18,6)) END AS juros, ";
            campoJme = "CASE WHEN daa01.daa01dtbaixa IS NULL " +
                    "THEN COALESCE(CAST(daa01json ->> 'juros' AS NUMERIC(18,6)), 0) + COALESCE(CAST(daa01json ->> 'multa' AS NUMERIC(18,6)), 0) + COALESCE(CAST(daa01json ->> 'encargos' AS NUMERIC(18,6)), 0) " +
                    "ELSE COALESCE(CAST(daa01json ->> 'jurosq' AS NUMERIC(18,6)), 0) + COALESCE(CAST(daa01json ->> 'multaq' AS NUMERIC(18,6)), 0) + COALESCE(CAST(daa01json ->> 'encargosq' AS NUMERIC(18,6)), 0) END AS jme, ";
        }

        Parametro parametroEmpresa = idsEmpresas != null && idsEmpresas.size() > 0 ? Parametro.criar("idsEmpresas", idsEmpresas) : null;
        Parametro parametroOpc = opc != null && opc != 2 ? Parametro.criar("opc", opc) : null;
        Parametro parametroNumeroInicial = filtraNumero ? Parametro.criar("numeroInicial", numeroInicial) : null;
        Parametro parametroNumeroFinal = filtraNumero ? Parametro.criar("numeroFinal", numeroFinal) : null;
        Parametro parametroDepartamento = departamentos != null && departamentos.size() > 0 ? Parametro.criar("idsDepartamentos", departamentos) : null;
        Parametro parametroDocumento = documentos != null && documentos.size() > 0 ? Parametro.criar("idsDocumentos", documentos) : null;
        Parametro parametroNaturezas = naturezas != null && naturezas.size() > 0 ? Parametro.criar("idsNaturezas", naturezas) : null;
        Parametro parametroEntidade = entidades != null && entidades.size() > 0 ? Parametro.criar("idsEntidades", entidades) : null;
        Parametro parametroRepresentante = representantes != null && representantes.size() > 0 ? Parametro.criar("idsRepresentantes", representantes) : null;
        Parametro parametroPortador = portadores != null && portadores.size() > 0 ? Parametro.criar("idsPortadores", portadores) : null;
        Parametro parametroOperacao = operacoes != null && operacoes.size() > 0 ? Parametro.criar("idsOperacoes", operacoes) : null;
        Parametro parametroDtVencIni = filtraVencimento ? Parametro.criar("dtVencIni", dataVenc[0]) : null;
        Parametro parametroDtVencFin = filtraVencimento ? Parametro.criar("dtVencFin", dataVenc[1]) : null;
        Parametro parametroDtLctoIni = filtraLancamento ? Parametro.criar("dtLctoIni", dataLancamento[0]) : null;
        Parametro parametroDtLctoFin = filtraLancamento ? Parametro.criar("dtLctoFin", dataLancamento[1]) : null;
        Parametro parametroDtEmissaoIni = filtraEmissao ? Parametro.criar("dtEmissaoIni", dataEmissao[0]) : null;
        Parametro parametroDtEmissaoFin = filtraEmissao ? Parametro.criar("dtEmissaoFin", dataEmissao[1]) : null;
        Parametro parametroDtPagBaixaIni = filtraPagBaixa ? Parametro.criar("dtPagBaixaIni", dataPagBaixa[0]) : null;
        Parametro parametroDtPagBaixaFin = filtraPagBaixa ? Parametro.criar("dtPagBaixaFin", dataPagBaixa[1]) : null;

        String camposAgrupamento = agrupaDeptoNatureza ? "abb11.abb11codigo, abb11.abb11nome, abf10.abf10codigo, abf10.abf10nome, " :
                agrupamento == "DE" ? "abb11.abb11codigo, abb11.abb11nome, " : "";
        String campoValor = valorDocumento + " AS valor, ";
        String desconto = "CASE WHEN daa01.daa01dtbaixa IS NULL THEN COALESCE(CAST(daa01json ->> 'desconto' AS NUMERIC(18,6)), 0) ELSE COALESCE(CAST(daa01json ->> 'descontoq' AS NUMERIC(18,6)), 0) END";
        // Com rateio, o desconto acompanha a proporção de cada linha, para não somar o desconto cheio em todas
        if (agrupaDeptoNatureza || agrupamento == "DE") {
            desconto = "ROUND((" + desconto + ") * COALESCE(" + valorDocumento + " / NULLIF(daa01.daa01valor, 0), 1), 2)";
        }
        String campoLiquido = agrupamento == "D" || agrupamento == "N" ?
                "COALESCE(daa01011.daa01011valor, daa01.daa01valor) + " + desconto + " AS liquido " :
                "CASE WHEN daa01.daa01dtbaixa IS NULL THEN daa01.daa01valor ELSE daa01liquido END AS liquido ";

        String sql = "SELECT DISTINCT abb01serie, abe01.abe01nome, abb01quita, daa01id, abe01.abe01codigo, abe01.abe01na, abb01.abb01num, abb01.abb01parcela, abb01.abb01data, " +
                camposAgrupamento +
                "aah01.aah01codigo, aah01.aah01nome, aah01.aah01na, abe01.abe01ni AS cnpj, daa01.daa01dtbaixa AS dtbaixa, " +
                "daa01.daa01dtvcton, daa01.daa01dtvctor, daa01.daa01dtpgto, daa01.daa01dtbaixa, " +
                campoValor +
                "aac10.aac10codigo AS codemp, aac10.aac10na AS nomeemp, abf15codigo, abf15nome, abf16codigo, abf16nome, " +
                "abe01rep.abe01codigo AS repcodigo, abe01rep.abe01na AS repna, daa01previsao, daa01json, " +
                campoJuros +
                campoJme +
                desconto + " AS desconto, " +
                campoLiquido +
                "FROM daa01 AS daa01 " +
                "INNER JOIN aac10 AS aac10 ON daa01eg = aac10id " +
                "LEFT JOIN daa0101 AS daa0101 ON daa0101.daa0101doc = daa01.daa01id " +
                "LEFT JOIN daa01011 AS daa01011 ON daa01011.daa01011depto = daa0101.daa0101id " +
                "LEFT JOIN abb01 AS abb01 ON abb01id = daa01central " +
                "LEFT JOIN abe01 AS abe01 ON abe01id = abb01ent " +
                "LEFT JOIN abe01 AS abe01rep ON abe01rep.abe01id = daa01rep0 " +
                "LEFT JOIN aah01 AS aah01 ON aah01id = abb01tipo " +
                "LEFT JOIN abb11 AS abb11 ON abb11.abb11id = daa0101.daa0101depto " +
                "LEFT JOIN abf10 AS abf10 ON abf10.abf10id = daa01011.daa01011nat " +
                "LEFT JOIN abf15 ON daa01port = abf15id " +
                "LEFT JOIN abf16 ON daa01oper = abf16id " +
                whereIdEmpresa +
                whereReceberRecebidos +
                whereReceberPagar +
                whereRecebidosPagos +
                whereDepartamento +
                whereDocumento +
                whereNum +
                whereNatureza +
                whereEntidade +
                whereRepresentante +
                whereVencimento +
                whereEmissao +
                whereDataPagBaixa +
                wherePortador +
                whereOperacao +
                whereOpc +
                whereLancamento +
                orderBy;

        return getAcessoAoBanco().buscarListaDeTableMap(sql, parametroEmpresa, parametroDepartamento, parametroDocumento, parametroNaturezas, parametroEntidade,
                parametroRepresentante, parametroNumeroInicial, parametroNumeroFinal, parametroOpc, parametroPortador, parametroOperacao,
                parametroDtVencIni, parametroDtVencFin, parametroDtLctoIni, parametroDtLctoFin, parametroDtEmissaoIni, parametroDtEmissaoFin,
                parametroDtPagBaixaIni, parametroDtPagBaixaFin);
    }

    private boolean isIntervaloPreenchido(LocalDate[] datas) {
        return datas != null && datas[0] != null && datas[1] != null;
    }

    private String formatarPeriodo(LocalDate[] datas) {
        DateTimeFormatter formato = DateTimeFormatter.ofPattern("dd/MM/yyyy");
        return "Período: " + datas[0].format(formato) + " à " + datas[1].format(formato);
    }

    private String buscarTipoClasse(Integer classe) {
        switch (classe) {
            case 0:
                return "Documentos A Receber";
            case 1:
                return "Documentos Recebidos";
            case 2:
                return "Documentos A Pagar";
            case 3:
                return "Documentos Pagos";
            case 4:
                return "Documentos a Receber e Recebidos";
            case 5:
                return "Documentos a Pagar e Pagos";
        }

        return null;
    }
}
//meta-sis-eyJkZXNjciI6IlNDRiAtIERvY3VtZW50b3MgLSBMQ1IiLCJ0aXBvIjoicmVsYXRvcmlvIn0=
//meta-sis-eyJkZXNjciI6IlNDRiAtIERvY3VtZW50b3MgLSBMQ1IiLCJ0aXBvIjoicmVsYXRvcmlvIn0=
//meta-sis-eyJkZXNjciI6IlNDRiAtIERvY3VtZW50b3MiLCJ0aXBvIjoicmVsYXRvcmlvIn0=
//meta-sis-eyJkZXNjciI6IlNDRiAtIERvY3VtZW50b3MiLCJ0aXBvIjoicmVsYXRvcmlvIn0=