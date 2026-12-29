package Inova.relatorios.scv

import br.com.multitec.utils.Utils
import sam.server.samdev.relatorio.RelatorioBase;
import sam.server.samdev.relatorio.DadosParaDownload
import sam.server.samdev.relatorio.TableMapDataSource
import sam.server.samdev.utils.Parametro;
import br.com.multitec.utils.collections.TableMap
import java.util.Map;
import java.util.HashMap;
import java.time.LocalDate


public class SCV_Impressao_Pedidos extends RelatorioBase {
    @Override
    public String getNomeTarefa() {
        return "SCV - Impressão Pedidos";
    }
    @Override
    public Map<String, Object> criarValoresIniciais() {
        Map<String, Object> filtrosDefault = new HashMap();
        filtrosDefault.put("numeroInicial", "000000001");
        filtrosDefault.put("numeroFinal", "999999999");
        filtrosDefault.put("pedEntSai", "0");
        return Utils.map("filtros", filtrosDefault);

    }
    @Override
    public DadosParaDownload executar() {
        Integer numInicial = getInteger("numeroInicial");
        Integer numFinal = getInteger("numeroFinal");
        Long idTipoDoc = getLong("tipoDoc");
        LocalDate[] dtEmissao = getIntervaloDatas("emissao");
        LocalDate[] dtEntrega = getIntervaloDatas("entrega");
        Long idPcds = getLong("pcd");
        List<Long> idsEntidades = getListLong("entidades");
        Integer entradaSaida = getInteger("pedEntSai")


        List<TableMap> dados = buscarDadosRelatorio(numInicial, numFinal, idTipoDoc, dtEmissao, dtEntrega, idPcds, idsEntidades, entradaSaida);
        List<TableMap> listItens = new ArrayList<>();
        if(dados == null || dados.size() == 0) interromper("Não foram encontrados registros com os filtros informado.")
        String caminhoImpressao = ""
        for(dado in dados){
            String codPCD = dado.getString("codPcd");
            caminhoImpressao = dado.getString("caminhoImpressao");
            if(caminhoImpressao == null || caminhoImpressao.isEmpty()) interromper("Não foi informado o diretório de impressão no PCD " + codPCD);

            Long idDoc = dado.getLong("eaa01id");

            List<TableMap> itens = buscarItensDoc(idDoc, dtEntrega, entradaSaida);
            for(item in itens){
                item.put("key", idDoc);

                listItens.add(item)
            }

            dado.put("key", idDoc);
        }

        if(!caminhoImpressao.isEmpty()) caminhoImpressao = tratarCaminhoImpressao(caminhoImpressao);

        preencherParametrosRelatorio();

        // Cria os sub-relatórios
        TableMapDataSource dsPrincipal = new TableMapDataSource(dados);
        dsPrincipal.addSubDataSource("dsItens", listItens, "key", "key");
        adicionarParametro("StreamSub1", carregarArquivoRelatorio(caminhoImpressao + "_S1"));

        return gerarPDF(caminhoImpressao, dsPrincipal);
    }
    private List<TableMap> buscarDadosRelatorio( Integer numInicial,  Integer numFinal, Long idTipoDoc, LocalDate[] dtEmissao, LocalDate[] dtEntrega,
                                                 Long idPcd, List<Long> idsEntidades, Integer entradaSaida){

        String whereNumDoc = numInicial != null && numFinal != null ? "WHERE abb01num BETWEEN :numInicial AND :numFinal " :
                             numInicial != null && numFinal == null ? "WHERE abb01num >= :numInicial " :
                             numInicial == null && numFinal != null ? "WHERE abb01num <= :numFinal " : "WHERE TRUE ";
        String whereTipoDoc = "AND aah01id = :idTipoDoc ";
        String whereDtEmiss = dtEmissao != null ? "AND abb01data BETWEEN :dtEmissaoIni AND :dtEmissaoFin " : ""
        String wherePCD = idPcd != null ? "AND abd01id = :idPcd " : "";
        String whereEntidades = idsEntidades != null && idsEntidades.size() > 0 ? "AND abe01id IN (:idsEntidades) " : "";
        String whereEntradaSaida = "AND eaa01esMov = " + entradaSaida + " ";

        Parametro parametroNumDocIni = numInicial != null ? Parametro.criar("numInicial", numInicial) : null;
        Parametro parametroNumDocFin = numFinal != null ? Parametro.criar("numFinal", numFinal) : null;
        Parametro parametroTipoDoc = Parametro.criar("idTipoDoc", idTipoDoc);
        Parametro parametroDtEmissaoIni = dtEmissao != null ? Parametro.criar("dtEmissaoIni", dtEmissao[0]) : null;
        Parametro parametroDtEmissaoFin = dtEmissao != null ? Parametro.criar("dtEmissaoFin", dtEmissao[1]) : null;
        Parametro parametroPCD = idPcd != null ? Parametro.criar("idPcd", idPcd) : null;


        String sql = " SELECT DISTINCT abd01codigo AS codPcd, eaa01id, aah01nome AS nomeTipoDoc, " +
                        "aah01codigo, abb01num AS numDoc, ent.abe01codigo AS codEntidade, ent.abe01nome AS nomeEntidade, " +
                        "eaa0101endereco AS enderecoEntidade, eaa0101numero AS numEnderecoEntidade, " +
                        "aag0201nome AS municipioEntidade, aag02uf AS ufEntidade, ent.abe01ni AS cnpjEntidade, " +
                        "eaa0102pcObs AS obsContato, eaa0101cep AS cepEntidade, " +
                        "eaa0101bairro AS bairroEntidade, eaa0101ddd AS ddEntidade, eaa0101fone AS foneEntidade, " +
                        "ent.abe01ie AS ieEntidade, abe30codigo AS codCondPgto, abe30nome AS condPgto, " +
                        "eaa01totItens AS totItens, CAST(eaa01json ->> 'ipi' AS NUMERIC(18,6)) AS totIPI, " +
                        "CAST(eaa01json ->> 'icms' AS NUMERIC(18,6)) AS totICMS, " +
                        "CAST(eaa01json ->> 'icms_st' AS NUMERIC(18,6)) AS totICMSST, " +
                        "CAST(eaa01json ->> 'frete_dest' AS NUMERIC(18,6)) AS totFrete, " +
                        "CAST(eaa01json ->> 'desconto' AS NUMERIC(18,6)) AS totDesconto, " +
                        "eaa01totDoc AS totalDocumento, eaa01obsContrib, eaa01obsUsoInt, " +
                        "desp.abe01na AS nomeDespacho, aab10user AS usuario, abb01data, eaa0102frete, " +
                        "eaa01esMov, abb0103data AS dtAprovacao, " +
                        "CAST(abd01camposCustom ->> 'diretorio_impressao' AS TEXT) AS caminhoImpressao, abb01aprovado, " +
                        "CAST(eaa01json ->> 'vlr_cbs' AS NUMERIC(18,6)) AS vlrCbs, " +
                        "CAST(eaa01json ->> 'vlr_ibs' AS NUMERIC(18,6)) AS vlrIbs " +
                        "FROM eaa01 " +
                        "INNER JOIN abb01 ON abb01id = eaa01central " +
                        "INNER JOIN abd01 ON abd01id = eaa01pcd "+
                        "LEFT JOIN abb0103 ON abb0103central = abb01id "+
                        "INNER JOIN aah01 ON aah01id = abb01tipo " +
                        "INNER JOIN abe01 AS ent ON ent.abe01id = abb01ent " +
                        "INNER JOIN eaa0101 ON eaa0101doc = eaa01id AND eaa0101principal = 1 " +
                        "LEFT JOIN abe30 ON abe30id = eaa01cp " +
                        "LEFT JOIN aag0201 ON aag0201id = eaa0101municipio " +
                        "LEFT JOIN aag02 ON aag02id = aag0201uf " +
                        "INNER JOIN eaa0102 ON eaa0102doc = eaa01id " +
                        "LEFT JOIN abe01 AS desp ON desp.abe01id = eaa0102despacho "+
                        "LEFT JOIN aab10 ON aab10id = abb01operUser "+
                        whereNumDoc +
                        whereTipoDoc +
                        whereDtEmiss +
                        wherePCD +
                        whereEntidades +
                        whereEntradaSaida +
                        "ORDER BY abb01num"

        return getAcessoAoBanco().buscarListaDeTableMap(sql, parametroNumDocIni, parametroNumDocFin, parametroTipoDoc, parametroDtEmissaoIni, parametroDtEmissaoFin, parametroPCD)

    }
    private List<TableMap> buscarItensDoc(Long eaa01id, LocalDate[] dtEntrega, Integer entradaSaida){
        String whereDtEntrega = dtEntrega == null ? "" :
                                dtEntrega[0] != null && dtEntrega[1] != null ? "AND eaa0103dtEntrega BETWEEN :dtInicial AND :dtFinal " :
                                dtEntrega[0] != null && dtEntrega[1]  == null ? "AND eaa0103dtEntrega >= :dtInicial " :
                                dtEntrega[0] == null && dtEntrega[1]  != null ? "AND eaa0103dtEntrega <= :dtFinal " : "";

        String sql = "SELECT eaa0103pedAtend, eaa0103seq, abm01codigo, eaa0103complem, aam06codigo, eaa0103qtComl, eaa0103unit, eaa0103total, " +
                "CAST(eaa0103json ->> 'aliq_icms' AS NUMERIC(18,6)) AS aliqICMS, CAST(eaa0103json ->> 'aliq_ipi' AS NUMERIC(18,6)) AS aliqIPI,  " +
                "eaa0103dtEntrega, eaa0103pedAtend, COALESCE(CAST(eaa0103json ->> 'tx_financ' AS NUMERIC(18,6)), 0.00) AS txFinanc "+
                "FROM eaa0103 " +
                "INNER JOIN abm01 ON abm01id = eaa0103item "+
                (entradaSaida == 0 ? "LEFT JOIN aam06 ON aam06id = eaa0103umComl " : "LEFT JOIN aam06 ON aam06id = abm01umu ") +
                "WHERE eaa0103doc = :eaa01id " +
                whereDtEntrega +
                "ORDER BY eaa0103seq ";

        Parametro parametroDtEntregaIni = dtEntrega != null && dtEntrega[0] != null ? Parametro.criar("dtInicial", dtEntrega[0]) : null;
        Parametro parametroDtEntregaFin = dtEntrega != null && dtEntrega[1] != null ? Parametro.criar("dtFinal", dtEntrega[1]) : null;
        Parametro parametroItem = Parametro.criar("eaa01id", eaa01id);

        return getAcessoAoBanco().buscarListaDeTableMap(sql, parametroDtEntregaIni, parametroDtEntregaFin, parametroItem );
    }
    private void preencherParametrosRelatorio(){

        TableMap dadosEmpresa = buscarDadosEmpresa(obterEmpresaAtiva().getAac10id());

        adicionarParametro("EMPRESA", dadosEmpresa.getString("aac10rs"));
        adicionarParametro("ENDERECO_EMPRESA", dadosEmpresa.getString("aac10endereco") + "," + dadosEmpresa.getString("aac10numero") + "," + dadosEmpresa.getString("aac10bairro"));
        adicionarParametro("MUNICIPIO_EMPRESA", dadosEmpresa.getString("municipio") + " - " + dadosEmpresa.getString("estado"));
        adicionarParametro("CNPJ_EMPRESA", dadosEmpresa.getString("aac10ni"));
        adicionarParametro("FONE_EMPRESA", "(" + dadosEmpresa.getString("aac10dddFone") + ") " + " " + dadosEmpresa.getString("aac10fone"));
        adicionarParametro("CEP_EMPRESA", dadosEmpresa.getString("aac10cep"));
        adicionarParametro("INSCRICAO_ESTAD_EMPRESA", dadosEmpresa.getString("aac1002ie"));
        adicionarParametro("SITE_EMPRESA", "www.inovatron.com");
    }
    private TableMap buscarDadosEmpresa(Long idEmpresa){
        String sql = "SELECT aac10rs, aac10endereco, aac10numero, aac10bairro, " +
                "aag0201nome AS municipio, aag02uf AS estado, aac1002ie, " +
                "aac10ni, aac10dddFone, aac10fone, aac10cep " +
                "FROM aac10 " +
                "INNER JOIN aag0201 ON aag0201id = aac10municipio "+
                "INNER JOIN aag02 ON aag02id = aag0201uf " +
                "LEFT JOIN aac1002 ON aac1002empresa = aac10id "+
                "WHERE aac10id = :idEmpresa";

        return getAcessoAoBanco().buscarUnicoTableMap(sql, Parametro.criar("idEmpresa", idEmpresa));
    }
    private String tratarCaminhoImpressao(String caminhoImpressao){
        String[] partes = caminhoImpressao.split("\\.");
        return partes[partes.length - 1];
    }
}
//meta-sis-eyJkZXNjciI6IlNDViAtIEltcHJlc3PDo28gUGVkaWRvcyIsInRpcG8iOiJyZWxhdG9yaW8ifQ==