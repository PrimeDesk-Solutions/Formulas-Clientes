package Inova.relatorios.spp;
import sam.server.samdev.relatorio.RelatorioBase;
import sam.server.samdev.relatorio.DadosParaDownload

import java.time.LocalDate;
import java.util.Map;
import java.util.HashMap;

import br.com.multitec.utils.Utils
import br.com.multitec.utils.DateUtils

import sam.server.samdev.utils.Parametro;
import br.com.multitec.utils.collections.TableMap;
import sam.server.samdev.relatorio.TableMapDataSource

public class SPP_Ficha_De_Custos extends RelatorioBase {
    @Override
    public String getNomeTarefa() {
        return "SPP - Ficha De Custos";
    }
    @Override
    public Map<String, Object> criarValoresIniciais() {
        Map<String,Object> filtrosDefault = new HashMap()
        filtrosDefault.put("quantidade","1");
        filtrosDefault.put("formulaIni","01");
        filtrosDefault.put("formulaFin","99");
        filtrosDefault.put("precoItem","0");
        filtrosDefault.put("impressao","0");
        filtrosDefault.put("precoItem","Custo Unitário");
        filtrosDefault.put("optionPrecoItem","0");
        filtrosDefault.put("chkPrecoItem",true);
        return Utils.map("filtros", filtrosDefault);
    }
    @Override
    public DadosParaDownload executar() {
        List<Long> idsItens = getListLong("itens");
        BigDecimal quantidade = getBigDecimal("quantidade");
        String nomeCampoPreco = getString("precoItem");
        boolean chkPrecoItem = getBoolean("chkPrecoItem");
        Integer impressao = getInteger("impressao");
        Integer formulaIni = getInteger("formulaIni");
        Integer formulaFin = getInteger("formulaFin");
        Integer optionPrecoItem = getInteger("optionPrecoItem");
        LocalDate dtPrecoItem = getLocalDate("dataPreco");
        List<TableMap> listProcessos = new ArrayList();
        List<TableMap> tmComponentes = new ArrayList();
        List<TableMap> tmAtividades = new ArrayList();
        List<TableMap> tmRecurso = new ArrayList();
        String campoPrecoItem = ""

        Map<Long, BigDecimal> mapValorItem = new HashMap<>();

        if(chkPrecoItem) campoPrecoItem = buscarCampoPrecoItem(nomeCampoPreco);

        if(impressao == 1) {
            List<TableMap> listRegistrosGeral = montarRegistrosExcel(idsItens, formulaIni, formulaFin, quantidade, optionPrecoItem, dtPrecoItem, campoPrecoItem, mapValorItem);

            return gerarXLSX("SPP_Ficha_De_Custos_Excel",listRegistrosGeral)
        }

        List<TableMap> listComposicoes = buscarComposicoes(idsItens, formulaIni, formulaFin);

        for(tmComposicao in listComposicoes ){
            BigDecimal totComponentes = BigDecimal.ZERO;
            Map<String, BigDecimal> mapTotalProcesso = new HashMap<>();
            Long idComposicao = tmComposicao.getLong("abp20id");
            tmComposicao.put("key",idComposicao);
            tmComposicao.put("quantidade",quantidade)

            List<TableMap> processos = buscarProcessos(idComposicao);
            List<TableMap> processosComposicaoPrincipal = buscarProcessosComposicaoPrincipal(idComposicao);
            List<TableMap> atividades = buscarAtividades(idComposicao);
            List<TableMap> recursos = buscarRecursos(idComposicao);

            tmComposicao.put("campoPreco", nomeCampoPreco);
            if(!chkPrecoItem) tmComposicao.put("campoPreco", "Nenhum");

            for(processo in processos){
                processo.put("key", idComposicao);

                listProcessos.add(processo);
            }

            for(processoPrincipal in processosComposicaoPrincipal){
                Long idProcessoPrincipal = processoPrincipal.getLong("abp2001id");
                List<TableMap> componentesPrincipais = buscarComponentesProcesso(idProcessoPrincipal);

                for(componentePrincipal in componentesPrincipais){
                    Integer tipoItem = componentePrincipal.getInteger("abm01tipo");
                    Long idItem = componentePrincipal.getLong("abm01id");

                    componentePrincipal.put("nivel", 0);
                    preencherValoresComponente(componentePrincipal, idComposicao, idComposicao, quantidade, optionPrecoItem, dtPrecoItem, campoPrecoItem, mapValorItem, mapTotalProcesso);

                    // Somente os componentes da composição principal compõem o custo (os itens "explodidos" já estão no custo do produto P)
                    totComponentes = totComponentes + componentePrincipal.getBigDecimal_Zero("totalItem");

                    tmComponentes.add(componentePrincipal);

                    // Produto (P) com composição: "explode" os componentes da composição do item
                    if(tipoItem != null && tipoItem.equals(1)){
                        List<TableMap> processosComposicaoSecundario = buscarProcessosComposicaoSecundario(idItem);
                        for(processoSecundario in processosComposicaoSecundario){
                            Long idProcessoSecundario = processoSecundario.getLong("abp2001id");
                            Long idComposicaoSecundaria = processoSecundario.getLong("abp20id");
                            List<TableMap> componentesSecundarios = buscarComponentesProcesso(idProcessoSecundario);

                            for(componenteSecundario in componentesSecundarios){
                                componenteSecundario.put("nivel", 1);
                                preencherValoresComponente(componenteSecundario, idComposicao, idComposicaoSecundaria, quantidade, optionPrecoItem, dtPrecoItem, campoPrecoItem, mapValorItem, mapTotalProcesso);

                                tmComponentes.add(componenteSecundario);
                            }
                        }
                    }
                }
            }

            if(atividades != null && atividades.size() > 0){
                for(atividade in atividades){
                    atividade.put("key",idComposicao);
                    tmAtividades.add(atividade)
                }
            }

            if(recursos != null && recursos.size() > 0){
                for(recurso in recursos){
                    recurso.put("key",idComposicao);
                    tmRecurso.add(recurso)
                }
            }


            tmComposicao.put("totComponentes", totComponentes);
            tmComposicao.put("totAtividades", BigDecimal.ZERO);
            tmComposicao.put("totProcessos", BigDecimal.ZERO);
            tmComposicao.put("custoTotal", tmComposicao.getBigDecimal_Zero("totComponentes") + tmComposicao.getBigDecimal_Zero("totAtividades") + tmComposicao.getBigDecimal_Zero("totProcessos")  );
            tmComposicao.put("precoSugerido", tmComposicao.getBigDecimal_Zero("custoTotal"));
            tmComposicao.put("custoOperacional", tmComposicao.getBigDecimal_Zero("custoTotal"));

        }

        mapValorItem.clear();

        def empresa = obterEmpresaAtiva();
        params.put("empresa",empresa.aac10codigo+"-"+empresa.aac10na)


        def sub1 = chkPrecoItem ? carregarArquivoRelatorio("SPP_Ficha_De_Custos_s1_Unitario") : carregarArquivoRelatorio("SPP_Ficha_De_Custos_s1")

        TableMapDataSource dsPrincipal = new TableMapDataSource(listComposicoes);
        dsPrincipal.addSubDataSource("dsComponentes", tmComponentes, "key", "key");
        dsPrincipal.addSubDataSource("dsAtividades", tmAtividades, "key", "key");
        dsPrincipal.addSubDataSource("dsRecursos", tmRecurso, "key", "key");
        dsPrincipal.addSubDataSource("dsProcessos", listProcessos, "key", "key");
        adicionarParametro("SUBREPORT_DIR", sub1)
        adicionarParametro("SUBREPORT_DIR2", carregarArquivoRelatorio("SPP_Ficha_De_Custos_s2"))
        adicionarParametro("SUBREPORT_DIR3", carregarArquivoRelatorio("SPP_Ficha_De_Custos_s3"))
        //adicionarParametro("SUBREPORT_DIR4", carregarArquivoRelatorio("SPP_FichaEngenhariaProdutos_s4"))


        return gerarPDF("SPP_Ficha_De_Custos_PDF",dsPrincipal)
    }

    private List<TableMap> buscarComposicoes(List<Long>idsItens, Integer formulaIni, Integer formulaFin){
        String whereItens = idsItens != null && idsItens.size() > 0 ? " AND abp20item in (:idsItens) " : "";
        // abp20bomCodigo é texto: compara como número para o filtro de/até funcionar ("5" está entre 2 e 10); códigos não numéricos ficam de fora quando há filtro
        String formulaNumerica = " CASE WHEN abp20bomCodigo ~ '^[0-9]+\$' THEN CAST(abp20bomCodigo AS INTEGER) END ";
        String whereFormula = formulaIni != null && formulaFin != null ? " AND " + formulaNumerica + " BETWEEN :formulaIni AND :formulaFin " :
                              formulaIni != null && formulaFin == null ? " AND " + formulaNumerica + " >= :formulaIni " :
                              formulaIni == null && formulaFin != null ? " AND " + formulaNumerica + " <= :formulaFin " : "";
        String whereDI = " AND abp20di IS NULL";
        Parametro parametroItens = idsItens != null && idsItens.size() > 0 ? Parametro.criar("idsItens",idsItens) : null;
        Parametro parametroFormulaIni = formulaIni != null ? Parametro.criar("formulaIni",formulaIni) : null;
        Parametro parametroFormulaFin = formulaFin != null ? Parametro.criar("formulaFin",formulaFin) : null;

        String sql = " SELECT abp20id,abm01id,abm01tipo,abm01codigo AS codProd, abm01na AS descrProd,umu.aam06codigo AS umu, umv.aam06codigo AS umv, " +
                " abp20id,abp20bomcodigo AS formula,abp20bomdtcria AS dtFormula, "+
                " abp20bomnumrev AS numRevisao, abp20bomdtrev AS dtRevisao "+
                " FROM abp20 "+
                " INNER JOIN abm01 ON abm01id = abp20item "+
                " LEFT JOIN aam06 AS umu ON umu.aam06id = abm01umu " +
                " INNER JOIN abm0101 ON abm0101item = abm01id "+
                " LEFT JOIN abm13 ON abm13id = abm0101comercial "+
                " LEFT JOIN aam06 AS umv ON umv.aam06id = abm13umv "+
                " WHERE TRUE " +
                whereItens +
                whereFormula +
                whereDI +
                " ORDER BY abm01codigo, abp20bomcodigo";

        return getAcessoAoBanco().buscarListaDeTableMap(sql,parametroItens, parametroFormulaIni, parametroFormulaFin)
    }

    private List<TableMap> buscarProcessos(Long idComposicao){
        String sql = "SELECT abp10codigo, abp10descr FROM abp2001 INNER JOIN abp10 ON abp10id = abp2001proc WHERE abp2001comp = :idComposicao ORDER BY abp10codigo";
        return getAcessoAoBanco().buscarListaDeTableMap(sql, Parametro.criar("idComposicao", idComposicao));
    }

    private List<TableMap> buscarProcessosComposicaoPrincipal(Long idComposicao){
        String sql = " SELECT abp2001id, abp10id, abp10codigo, abp10descr "+
                " FROM abp2001 "+
                " INNER JOIN abp10 ON abp10id = abp2001proc "+
                " WHERE abp2001comp = :idComposicao " +
                " ORDER BY abp2001seq ";

        return getAcessoAoBanco().buscarListaDeTableMap(sql, Parametro.criar("idComposicao", idComposicao));
    }

    private List<TableMap> buscarProcessosComposicaoSecundario(Long idProduto){
        String sql = " SELECT abp20id, abp2001id, abp10id, abp10codigo, abp10descr "+
                " FROM abp20 "+
                " INNER JOIN abp2001 ON abp2001comp = abp20id "+
                " INNER JOIN abp10 ON abp10id = abp2001proc "+
                " WHERE abp20item = :idProduto " +
                " AND abp20di IS NULL "+
                " ORDER BY abp2001seq ";

        return getAcessoAoBanco().buscarListaDeTableMap(sql, Parametro.criar("idProduto", idProduto));
    }

    private List<TableMap> buscarComponentesProcesso(Long idProcesso){
        String sql = " SELECT abm01id, abm01tipo, abm01codigo, abm01na, abp10codigo, abp10descr, aam06codigo, abp20011perda AS perda, abp20011qt AS qtd, abp20011det, abp20011seq AS seq, "+
                " CASE WHEN abm01tipo = 0 THEN 'M' WHEN abm01tipo = 1 THEN 'P' WHEN abm01tipo = 2 THEN 'Merc' ELSE 'Serv' END AS tipoItem " +
                " FROM abp20011 "+
                " INNER JOIN abp2001 ON abp2001id = abp20011proc "+
                " INNER JOIN abp10 ON abp10id = abp2001proc "+
                " INNER JOIN abm01 ON abm01id = abp20011item "+
                " LEFT JOIN aam06 ON aam06id = abm01umu "+
                " WHERE abp20011proc = :idProcesso " +
                " ORDER BY abp20011seq ";

        return getAcessoAoBanco().buscarListaDeTableMap(sql, Parametro.criar("idProcesso", idProcesso));
    }

    private void preencherValoresComponente(TableMap componente, Long idComposicao, Long idComposicaoComponente, BigDecimal quantidade, Integer optionPrecoItem, LocalDate dtPrecoItem, String campoPrecoItem, Map<Long, BigDecimal> mapValorItem, Map<String, BigDecimal> mapTotalProcesso){
        String codProcesso = componente.getString("abp10codigo");
        String chaveProcesso = idComposicaoComponente.toString() + "/" + codProcesso;
        if(!mapTotalProcesso.containsKey(chaveProcesso)) mapTotalProcesso.put(chaveProcesso, obterTotalGeralPorProcesso(idComposicaoComponente, codProcesso));

        Long idItem = componente.getLong("abm01id");
        BigDecimal valorItem = buscarValorItem(idItem, optionPrecoItem, dtPrecoItem, campoPrecoItem, mapValorItem);

        componente.put("valorItem", valorItem);
        componente.put("key", idComposicao);
        componente.put("qtdFinal", componente.getBigDecimal_Zero("qtd") * quantidade);
        componente.put("totalItem", componente.getBigDecimal_Zero("valorItem") * componente.getBigDecimal_Zero("qtdFinal"));
        componente.put("totalProcesso", mapTotalProcesso.get(chaveProcesso));
        componente.put("percentual", (componente.getBigDecimal_Zero("qtdFinal") / quantidade) * 100);
    }

    private buscarAtividades(Long idComposicao ){
        String sql = " SELECT abp1001seq, abp01codigo, abp01descr, abp10codigo, abp10descr, abp1001minativ AS tempo, abp1001minsetup AS tempoSetup "+
                " FROM abp2001 "+
                " INNER JOIN abp10 ON abp10id = abp2001proc "+
                " INNER JOIN abp1001 ON abp1001proc = abp10id "+
                " INNER JOIN abp01 ON abp01id = abp1001ativ "+
                " WHERE abp2001comp = :idComposicao "+
                " ORDER BY abp10codigo, abp1001seq "

        Parametro p1 = Parametro.criar("idComposicao",idComposicao);
        return getAcessoAoBanco().buscarListaDeTableMap(sql,p1);
    }

    private buscarRecursos(Long idComposicao){
        String sql = " SELECT DISTINCT abp2001seq,abp10codigo,abp10descr,abb20codigo, abb20nome "+
                " FROM abp2001 "+
                " INNER JOIN abp10 on abp10id = abp2001proc "+
                " INNER JOIN abp1001 on abp1001proc = abp10id "+
                " INNER JOIN abp01 on abp01id = abp1001ativ "+
                " INNER JOIN abb20 on abb20id = abp01bem "+
                " WHERE abp2001comp = :idComposicao ";

        Parametro p1 = Parametro.criar("idComposicao",idComposicao);

        return getAcessoAoBanco().buscarListaDeTableMap(sql,p1);
    }

    // Excel: monta uma lista "plana" (sem sub-relatório) com os componentes da composição e, logo abaixo de cada produto (P),
    // os componentes da composição desse produto, seguindo a mesma lógica do PDF
    private List<TableMap> montarRegistrosExcel(List<Long> idsItens, Integer formulaIni, Integer formulaFin, BigDecimal quantidade, Integer optionPrecoItem, LocalDate dtPrecoItem, String campoPrecoItem, Map<Long, BigDecimal> mapValorItem){
        List<TableMap> registros = new ArrayList<>();
        Map<Long, List<TableMap>> mapAtividades = new HashMap<>();
        List<TableMap> listComposicoes = buscarComposicoes(idsItens, formulaIni, formulaFin);

        for(tmComposicao in listComposicoes){
            Long idComposicao = tmComposicao.getLong("abp20id");
            List<TableMap> processosComposicaoPrincipal = buscarProcessosComposicaoPrincipal(idComposicao);

            for(processoPrincipal in processosComposicaoPrincipal){
                List<TableMap> atividadesPrincipal = buscarAtividadesProcesso(processoPrincipal.getLong("abp10id"), mapAtividades);
                List<TableMap> componentesPrincipais = buscarComponentesProcesso(processoPrincipal.getLong("abp2001id"));

                for(componentePrincipal in componentesPrincipais){
                    adicionarRegistrosExcel(registros, tmComposicao, componentePrincipal, atividadesPrincipal, quantidade, optionPrecoItem, dtPrecoItem, campoPrecoItem, mapValorItem);

                    Integer tipoItem = componentePrincipal.getInteger("abm01tipo");
                    if(tipoItem == null || !tipoItem.equals(1)) continue;

                    List<TableMap> processosComposicaoSecundario = buscarProcessosComposicaoSecundario(componentePrincipal.getLong("abm01id"));
                    for(processoSecundario in processosComposicaoSecundario){
                        List<TableMap> atividadesSecundario = buscarAtividadesProcesso(processoSecundario.getLong("abp10id"), mapAtividades);
                        List<TableMap> componentesSecundarios = buscarComponentesProcesso(processoSecundario.getLong("abp2001id"));

                        for(componenteSecundario in componentesSecundarios){
                            adicionarRegistrosExcel(registros, tmComposicao, componenteSecundario, atividadesSecundario, quantidade, optionPrecoItem, dtPrecoItem, campoPrecoItem, mapValorItem);
                        }
                    }
                }
            }
        }

        mapAtividades.clear();

        return registros;
    }

    private void adicionarRegistrosExcel(List<TableMap> registros, TableMap composicao, TableMap componente, List<TableMap> atividades, BigDecimal quantidade, Integer optionPrecoItem, LocalDate dtPrecoItem, String campoPrecoItem, Map<Long, BigDecimal> mapValorItem){
        Integer tipoComposicao = composicao.getInteger("abm01tipo");
        Integer tipoComponente = componente.getInteger("abm01tipo");
        BigDecimal valorItem = buscarValorItem(componente.getLong("abm01id"), optionPrecoItem, dtPrecoItem, campoPrecoItem, mapValorItem);
        BigDecimal qtdFinal = componente.getBigDecimal_Zero("qtd") * quantidade;

        TableMap registro = new TableMap();
        registro.put("codProdComp", composicao.getString("codProd"));
        registro.put("descrProdComp", composicao.getString("descrProd"));
        registro.put("umuComp", composicao.getString("umu"));
        registro.put("umvComp", composicao.getString("umv"));
        registro.put("formula", composicao.getString("formula"));
        registro.put("dtFormula", composicao.get("dtFormula"));
        registro.put("dtRevisao", composicao.get("dtRevisao"));
        registro.put("mpsComp", obterSiglaTipoItem(tipoComposicao));
        registro.put("codItemComponente", componente.getString("abm01codigo"));
        registro.put("naItemComponente", componente.getString("abm01na"));
        registro.put("umuComponente", componente.getString("aam06codigo"));
        registro.put("codProcesso", componente.getString("abp10codigo"));
        registro.put("descrProcesso", componente.getString("abp10descr"));
        registro.put("mpsComponente", obterSiglaTipoItem(tipoComponente));
        registro.put("seq", componente.getInteger("seq"));
        registro.put("perda", componente.getBigDecimal("perda"));
        registro.put("valorItem", valorItem);
        registro.put("qtdFinal", qtdFinal);
        registro.put("totalItem", valorItem * qtdFinal);

        // Assim como antes, o componente é repetido para cada atividade do processo; sem atividades, sai uma linha só
        if(atividades == null || atividades.size() == 0){
            registros.add(registro);
            return;
        }

        for(atividade in atividades){
            TableMap registroAtividade = new TableMap();
            registroAtividade.putAll(registro);
            registroAtividade.put("codAtiv", atividade.getString("abp01codigo"));
            registroAtividade.put("descrAtiv", atividade.getString("abp01descr"));
            registroAtividade.put("procProdutivo", atividade.getString("abp10codigo"));
            registroAtividade.put("descrProcProdutivo", atividade.getString("abp10descr"));
            registroAtividade.put("tempo", atividade.get("tempo"));
            registroAtividade.put("tempoSetup", atividade.get("tempoSetup"));

            registros.add(registroAtividade);
        }
    }

    private List<TableMap> buscarAtividadesProcesso(Long idProcesso, Map<Long, List<TableMap>> mapAtividades){
        if(mapAtividades.containsKey(idProcesso)) return mapAtividades.get(idProcesso);

        String sql = " SELECT abp1001seq, abp01codigo, abp01descr, abp10codigo, abp10descr, abp1001minativ AS tempo, abp1001minsetup AS tempoSetup "+
                " FROM abp10 "+
                " INNER JOIN abp1001 ON abp1001proc = abp10id "+
                " LEFT JOIN abp01 ON abp01id = abp1001ativ "+
                " WHERE abp10id = :idProcesso "+
                " ORDER BY abp1001seq ";

        List<TableMap> atividades = getAcessoAoBanco().buscarListaDeTableMap(sql, Parametro.criar("idProcesso", idProcesso));
        mapAtividades.put(idProcesso, atividades);

        return atividades;
    }

    private String obterSiglaTipoItem(Integer tipoItem){
        if(tipoItem == null) return null;
        if(tipoItem.equals(0)) return "M";
        if(tipoItem.equals(1)) return "P";
        return "S";
    }

    private obterTotalGeralPorProcesso(Long idComposicao, String codProcesso){
        String sql = "SELECT SUM(abp20011qt) AS qtdTotal "+
                " FROM abp2001   "+
                " INNER JOIN abp20011 ON abp20011proc = abp2001id   "+
                " INNER JOIN abm01 ON abm01id = abp20011item   "+
                " INNER JOIN abp10 ON abp10id = abp2001proc   "+
                " INNER JOIN aam06 ON aam06id = abm01umu  "+
                " WHERE abp2001comp = :idComposicao "+
                " AND abp10codigo = :codProcesso "+
                " GROUP BY abp10codigo, abp10descr ";

        Parametro p1 = Parametro.criar("idComposicao",idComposicao);
        Parametro p2 = Parametro.criar("codProcesso",codProcesso);

        return getAcessoAoBanco().obterBigDecimal(sql, p1,p2)

    }
    private String buscarCampoPrecoItem(String nomeCampoPreco){
        switch(nomeCampoPreco){
            case "Custo Unitário":
                return "preco_diverso_custo";
            case "Médio":
                return "abm0101pmu";
            case "Maior":
                return "preco_diverso_maior";
            case "Menor":
                return "preco_diverso_menor";
            case "Último":
                return "preco_diverso_ultimo";
            default:
                return "custo_presumido";
                break;
        }
    }
    private BigDecimal buscarValorItem(Long idItem, optionPrecoItem, LocalDate dtPrecoItem, String campoPrecoItem, Map<Long, BigDecimal> mapValorItem){
        if(mapValorItem.containsKey(idItem)) return mapValorItem.get(idItem);

        BigDecimal precoItem = BigDecimal.ZERO;

        if(optionPrecoItem == 0){
            precoItem = buscarPrecoAtualItem(idItem, campoPrecoItem);
        } else {
            precoItem = buscarPrecoItemNaData(idItem, campoPrecoItem, dtPrecoItem);
        }

        mapValorItem.put(idItem, precoItem);

        return precoItem;
    }
    private BigDecimal buscarPrecoAtualItem(Long idItem, String campoPrecoItem){
        String sql = "SELECT CAST(abm0101json ->> '" + campoPrecoItem + "' AS NUMERIC(18,6)) AS valorItem " + " FROM abm0101 WHERE abm0101item = :idItem";

        return getAcessoAoBanco().obterBigDecimal(sql, Parametro.criar("idItem", idItem));
    }
    private BigDecimal buscarPrecoItemNaData(Long idItem, String campoPrecoItem, LocalDate dtPrecoItem){
        String sql = "SELECT CAST(bcc01json ->> '" + campoPrecoItem + "' AS NUMERIC(18,6)) AS valorItem " +
                        " FROM bcc01 " +
                        " WHERE bcc01item = :idItem " +
                        " AND bcc01data <= :dtPrecoItem " +
                        " ORDER BY bcc01id DESC, bcc01data DESC " +
                        " LIMIT 1 "

        TableMap tmEstoque = getSession().createQuery(sql)
                                .setParameter("idItem", idItem)
                                .setParameter("dtPrecoItem", dtPrecoItem)
                                .getUniqueTableMap()


        return tmEstoque != null ? tmEstoque.getBigDecimal_Zero("valorItem") : BigDecimal.ZERO;
    }
}
//meta-sis-eyJkZXNjciI6IlNQUCAtIEZpY2hhIERlIEVuZ2VuaGFyaWEgZGUgUHJvZHV0b3MiLCJ0aXBvIjoicmVsYXRvcmlvIn0=