package Inova.relatorios.spp;
import sam.server.samdev.relatorio.RelatorioBase;
import sam.server.samdev.relatorio.DadosParaDownload;
import java.util.Map;
import java.util.HashMap;

import br.com.multitec.utils.Utils
import br.com.multitec.utils.DateUtils

import sam.server.samdev.utils.Parametro;
import br.com.multitec.utils.collections.TableMap;
import sam.server.samdev.relatorio.TableMapDataSource

public class SPP_FichaEngenhariaProdutos extends RelatorioBase {
    @Override
    public String getNomeTarefa() {
        return "SPP - Ficha De Engenharia de Produtos";
    }
    @Override
    public Map<String, Object> criarValoresIniciais() {
        Map<String,Object> filtrosDefault = new HashMap()
        filtrosDefault.put("quantidade","1");
        filtrosDefault.put("precoItem","0");
        filtrosDefault.put("impressao","0");
        filtrosDefault.put("formulaIni","01");
        filtrosDefault.put("formulaFin","99");
        return Utils.map("filtros", filtrosDefault);
    }
    @Override
    public DadosParaDownload executar() {
        List<Long> idsItens = getListLong("itens");
        Integer quantidade = getBigDecimal("quantidade");
        Integer impressao = getInteger("impressao");
        Integer formulaIni = getInteger("formulaIni")
        Integer formulaFin = getInteger("formulaFin")
        List<TableMap> listAtividades = new ArrayList();
        List<TableMap> tmRecurso = new ArrayList();
        List<TableMap> processosComponentesGeral = new ArrayList<>();
        List<TableMap> listProcessos = new ArrayList<>();


        List<TableMap> listComposicoes = buscarComposicoes(idsItens, formulaIni, formulaFin);

        if(impressao == 1) {
            List<TableMap> dados = montarRegistrosExcel(listComposicoes, quantidade)
            return gerarXLSX("SPP_FichaEngenhariaProdutos_Excel",dados )
        }

        for(tmComposicao in listComposicoes ){
            Long idComposicao = tmComposicao.getLong("abp20id");
            tmComposicao.put("key",idComposicao);
            tmComposicao.put("quantidade",quantidade)

            List<TableMap> processosComposicaoPrincipal = buscarProcessosComposicaoPrincipal(idComposicao);
            List<TableMap> recursos = buscarRecursos(idComposicao);

            for(processoPrincipal in processosComposicaoPrincipal){
                comporProcessos(processoPrincipal, listProcessos, idComposicao);

                Long idProcessoPrincipal = processoPrincipal.getLong("abp2001id")
                List<TableMap> componentesPrincipais = buscarComponentesProcessoPrincipal(idProcessoPrincipal);

                if(componentesPrincipais != null && componentesPrincipais.size() > 0){
                    for(componentePrincipal in componentesPrincipais){
                        Integer tipoItem = componentePrincipal.getInteger("abm01tipo");
                        Long idItem = componentePrincipal.getLong("abm01id");
                        String codProcessoPrincippal = processoPrincipal.getString("abp10codigo");
                        String descrProcessoPrincipal = processoPrincipal.getString("abp10descr");

                        componentePrincipal.put("nivel", 0);
                        componentePrincipal.put("processo", codProcessoPrincippal + "  " + descrProcessoPrincipal);
                        componentePrincipal.put("key", idComposicao)

                        processosComponentesGeral.add(componentePrincipal);

                        if(tipoItem.equals(1)){
                            List<TableMap> processosComposicaoSecundario = buscarProcessosComposicaoSecundario(idItem);
                            for(processoSecundario in processosComposicaoSecundario){
                                comporProcessos(processoSecundario, listProcessos, idComposicao);
                                Long idProcessoSecundario = processoSecundario.getLong("abp2001id");
                                List<TableMap> componentesSecundarios = buscarComponentesProcessoSecundario(idProcessoSecundario);
                                for(componenteSecundario in componentesSecundarios){
                                    String codProcessoSecundario = processoSecundario.getString("abp10codigo");
                                    String descrProcessoSecundario = processoSecundario.getString("abp10descr");

                                    componenteSecundario.put("nivel", 1);
                                    componenteSecundario.put("processo", codProcessoSecundario + "  " + descrProcessoSecundario);
                                    componenteSecundario.put("key", idComposicao);

                                    processosComponentesGeral.add(componenteSecundario)
                                }
                            }
                        }
                    }
                }
            }

            if(recursos != null && recursos.size() > 0){
                for(recurso in recursos){
                    recurso.put("key",idComposicao);
                    tmRecurso.add(recurso)
                }
            }

        }

        listProcessos = listProcessos.unique(); // Remove registros duplicados

        ordenar(listProcessos);

        for(processo in listProcessos){
            Long idProcesso = processo.getLong("abp10id")
            List<TableMap> atividades = buscarAtividadesPorProcesso(idProcesso);
            for(atividade in atividades){
                atividade.put("key", processo.getLong("key"));
                listAtividades.add(atividade);
            }
        }

        params.put("empresa",obterEmpresaAtiva().aac10codigo+"-"+obterEmpresaAtiva().aac10na)


        TableMapDataSource dsPrincipal = new TableMapDataSource(listComposicoes);
        dsPrincipal.addSubDataSource("dsComponentes", processosComponentesGeral, "key", "key");
        dsPrincipal.addSubDataSource("dsAtividades", listAtividades, "key", "key");
        dsPrincipal.addSubDataSource("dsRecursos", tmRecurso, "key", "key");
        dsPrincipal.addSubDataSource("dsProcessos", listProcessos, "key", "key");
        adicionarParametro("SUBREPORT_DIR", carregarArquivoRelatorio("SPP_FichaEngenhariaProdutos_s1"))
        adicionarParametro("SUBREPORT_DIR2", carregarArquivoRelatorio("SPP_FichaEngenhariaProdutos_s2"))
        adicionarParametro("SUBREPORT_DIR3", carregarArquivoRelatorio("SPP_FichaEngenhariaProdutos_s3"))
        adicionarParametro("SUBREPORT_DIR4", carregarArquivoRelatorio("SPP_FichaEngenhariaProdutos_s4"))

        return gerarPDF("SPP_FichaEngenhariaProdutos",dsPrincipal)
    }

    private List<TableMap> buscarComposicoes(List<Long>idsItens, Integer formulaIni, Integer formulaFin){
        String whereItens = idsItens != null && idsItens.size() > 0 ? " AND abp20item in (:idsItens) " : "";
        // abp20bomCodigo é texto: compara como número para o filtro de/até funcionar ("5" está entre 2 e 10); códigos não numéricos ficam de fora quando há filtro
        String formulaNumerica = " CASE WHEN abp20bomCodigo ~ '^[0-9]+\$' THEN CAST(abp20bomCodigo AS INTEGER) END ";
        String whereFormula = formulaIni != null && formulaFin != null ? " AND " + formulaNumerica + " BETWEEN :formulaIni AND :formulaFin " :
                formulaIni != null && formulaFin == null ? " AND " + formulaNumerica + " >= :formulaIni " :
                        formulaIni == null && formulaFin != null ? " AND " + formulaNumerica + " <= :formulaFin " : "";

        String sql = " SELECT abm01id,abm01codigo AS codProd, abm01na AS descrProd,umu.aam06codigo AS umu, umv.aam06codigo AS umv, abp20id,abp20bomcodigo AS formula,abp20bomdtcria AS dtFormula, "+
                " abp20bomnumrev AS numRevisao, abp20bomdtrev AS dtRevisao, abp20det "+
                " FROM abp20 "+
                " INNER JOIN abm01 ON abm01id = abp20item "+
                " LEFT JOIN aam06 AS umu ON umu.aam06id = abm01umu " +
                " INNER JOIN abm0101 ON abm0101item = abm01id "+
                " LEFT JOIN abm13 ON abm13id = abm0101comercial "+
                " LEFT JOIN aam06 AS umv ON umv.aam06id = abm13umv "+
                " WHERE TRUE " +
                whereItens +
                whereFormula +
                " AND abp20di IS NULL "+
                "ORDER BY abm01codigo, abp20bomcodigo";

        Parametro parametroItens = idsItens != null && idsItens.size() > 0 ? Parametro.criar("idsItens",idsItens) : null;
        Parametro parametroFormulaIni = formulaIni != null ? Parametro.criar("formulaIni",formulaIni) : null;
        Parametro parametroFormulaFin = formulaFin != null ? Parametro.criar("formulaFin",formulaFin) : null;

        return getAcessoAoBanco().buscarListaDeTableMap(sql,parametroItens, parametroFormulaIni, parametroFormulaFin);
    }

    private void comporProcessos(TableMap processoComposicao, List<TableMap> listProcessos, Long idComposicao){
        TableMap processo = new TableMap();
        processo.put("abp10id", processoComposicao.getLong("abp10id"));
        processo.put("abp10codigo", processoComposicao.getString("abp10codigo"));
        processo.put("abp10descr", processoComposicao.getString("abp10descr"));
        processo.put("key", idComposicao);
        listProcessos.add(processo);
    }

    private List<TableMap> buscarProcessosComposicaoPrincipal(Long idComposicao){
        String sql = " SELECT abp2001id, abp10id, abp10codigo, abp10descr "+
                " FROM abp2001  "+
                " INNER JOIN abp10 on abp10id = abp2001proc  "+
                " WHERE abp2001comp = :idComposicao " +
                " ORDER BY abp2001seq ";

        Parametro p1 = Parametro.criar("idComposicao",idComposicao);

        return getAcessoAoBanco().buscarListaDeTableMap(sql,p1);

    }

    private List<TableMap> buscarProcessosComposicaoSecundario(Long idProduto){
        String sql = " SELECT abp2001id, abp10id, abp10codigo, abp10descr "+
                " FROM abp20 "+
                " INNER JOIN abp2001 ON abp2001comp = abp20id "+
                " INNER JOIN abp10 on abp10id = abp2001proc  "+
                " WHERE abp20item = :idProduto " +
                " AND abp20di IS NULL "+
                " ORDER BY abp2001seq ";

        Parametro p1 = Parametro.criar("idProduto",idProduto);

        return getAcessoAoBanco().buscarListaDeTableMap(sql,p1);

    }
    private buscarComponentesProcessoPrincipal(Long idProcesso){
        String sql = " SELECT abm01tipo, abm01id, abm01codigo, abm01na, " +
                " aam06codigo,abp20011perda as perda,abp20011qt, abp20011det, "+
                " CASE WHEN abm01tipo = 0 THEN 'M' " +
                " WHEN abm01tipo = 1 THEN 'P' " +
                " WHEN abm01tipo = 2 THEN 'Merc' " +
                " ELSE 'Serv' END AS tipoItem "+
                " FROM abp20011 "+
                " INNER JOIN abm01 on abm01id = abp20011item  "+
                " LEFT JOIN aam06 on aam06id = abm01umu "+
                " WHERE abp20011proc = :idProcesso " +
                " ORDER BY abp20011seq ";

        Parametro p1 = Parametro.criar("idProcesso",idProcesso);

        return getAcessoAoBanco().buscarListaDeTableMap(sql,p1);
    }
    private List<TableMap> buscarComponentesProcessoSecundario(Long idProcesso){
        String sql = "SELECT abm01codigo, abm01na, " +
                " CASE WHEN abm01tipo = 0 THEN 'M'" +
                " WHEN abm01tipo = 1 THEN 'P'" +
                " WHEN abm01tipo = 2 THEN 'Merc' ELSE 'Serv' END AS tipoItem, " +
                " aam06codigo, abp20011qt, abp20011det " +
                " FROM abp20011 " +
                " INNER JOIN abm01 ON abm01id = abp20011item " +
                " LEFT JOIN aam06 on aam06id = abm01umu "+
                " INNER JOIN abp2001 ON abp2001id = abp20011proc "+
                " INNER JOIN abp20 ON abp20id = abp2001comp "+
                " WHERE abp20011proc = :idProcesso " +
                " AND abp20di IS NULL " +
                " ORDER BY abp20011seq";

        return getAcessoAoBanco().buscarListaDeTableMap(sql, Parametro.criar("idProcesso", idProcesso))
    }

    private buscarAtividadesPorProcesso(Long idProcesso ){
        String sql = " SELECT abp1001seq, abp01codigo, abp01descr, abp10codigo, abp10descr, abp1001minativ AS tempo, abp1001minsetup AS tempoSetup "+
                " FROM abp10 "+
                " INNER JOIN abp1001 ON abp1001proc = abp10id "+
                " INNER JOIN abp01 ON abp01id = abp1001ativ "+
                " WHERE abp10id = :idProcesso "+
                " ORDER BY abp10codigo, abp1001seq "

        Parametro p1 = Parametro.criar("idProcesso",idProcesso);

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
    private List<TableMap> montarRegistrosExcel(List<TableMap> listComposicoes, Integer quantidade){
        List<TableMap> registros = new ArrayList<>();
        Map<Long, List<TableMap>> mapAtividades = new HashMap<>();

        for(tmComposicao in listComposicoes){
            Long idComposicao = tmComposicao.getLong("abp20id");
            String mpsComp = obterSiglaTipoItem(buscarTipoItem(tmComposicao.getLong("abm01id")));
            List<TableMap> processosComposicaoPrincipal = buscarProcessosComposicaoPrincipal(idComposicao);

            for(processoPrincipal in processosComposicaoPrincipal){
                List<TableMap> atividadesPrincipal = buscarAtividadesProcessoExcel(processoPrincipal.getLong("abp10id"), mapAtividades);
                List<TableMap> componentesPrincipais = buscarComponentesProcessoExcel(processoPrincipal.getLong("abp2001id"));

                for(componentePrincipal in componentesPrincipais){
                    adicionarRegistrosExcel(registros, tmComposicao, mpsComp, componentePrincipal, atividadesPrincipal, quantidade);

                    Integer tipoItem = componentePrincipal.getInteger("abm01tipo");
                    if(tipoItem == null || !tipoItem.equals(1)) continue;

                    List<TableMap> processosComposicaoSecundario = buscarProcessosComposicaoSecundario(componentePrincipal.getLong("abm01id"));
                    for(processoSecundario in processosComposicaoSecundario){
                        List<TableMap> atividadesSecundario = buscarAtividadesProcessoExcel(processoSecundario.getLong("abp10id"), mapAtividades);
                        List<TableMap> componentesSecundarios = buscarComponentesProcessoExcel(processoSecundario.getLong("abp2001id"));

                        for(componenteSecundario in componentesSecundarios){
                            adicionarRegistrosExcel(registros, tmComposicao, mpsComp, componenteSecundario, atividadesSecundario, quantidade);
                        }
                    }
                }
            }
        }

        mapAtividades.clear();

        return registros;
    }

    private void adicionarRegistrosExcel(List<TableMap> registros, TableMap composicao, String mpsComp, TableMap componente, List<TableMap> atividades, Integer quantidade){
        BigDecimal qtdFinal = componente.getBigDecimal_Zero("qtd") * quantidade;

        TableMap registro = new TableMap();
        registro.put("codProdComp", composicao.getString("codProd"));
        registro.put("descrProdComp", composicao.getString("descrProd"));
        registro.put("umuComp", composicao.getString("umu"));
        registro.put("umvComp", composicao.getString("umv"));
        registro.put("formula", composicao.getString("formula"));
        registro.put("dtFormula", composicao.get("dtFormula"));
        registro.put("dtRevisao", composicao.get("dtRevisao"));
        registro.put("mpsComp", mpsComp);
        registro.put("quantidade", quantidade);
        registro.put("codItemComponente", componente.getString("abm01codigo"));
        registro.put("naItemComponente", componente.getString("abm01na"));
        registro.put("umuComponente", componente.getString("aam06codigo"));
        registro.put("codProcesso", componente.getString("abp10codigo"));
        registro.put("descrProcesso", componente.getString("abp10descr"));
        registro.put("mpsComponente", obterSiglaTipoItem(componente.getInteger("abm01tipo")));
        registro.put("seq", componente.getInteger("seq"));
        registro.put("perda", componente.getBigDecimal("perda"));
        registro.put("qtdFinal", qtdFinal);
        registro.put("totalItem", BigDecimal.ZERO); // A ficha de engenharia não trabalha com preço dos componentes
        registro.put("percentual", (qtdFinal / quantidade) * 100);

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

    private List<TableMap> buscarComponentesProcessoExcel(Long idProcesso){
        String sql = " SELECT abm01id, abm01tipo, abm01codigo, abm01na, abp10codigo, abp10descr, aam06codigo, abp20011perda AS perda, abp20011qt AS qtd, abp20011seq AS seq "+
                " FROM abp20011 "+
                " INNER JOIN abp2001 ON abp2001id = abp20011proc "+
                " INNER JOIN abp10 ON abp10id = abp2001proc "+
                " INNER JOIN abm01 ON abm01id = abp20011item "+
                " LEFT JOIN aam06 ON aam06id = abm01umu "+
                " WHERE abp20011proc = :idProcesso " +
                " ORDER BY abp20011seq ";

        return getAcessoAoBanco().buscarListaDeTableMap(sql, Parametro.criar("idProcesso", idProcesso));
    }

    private List<TableMap> buscarAtividadesProcessoExcel(Long idProcesso, Map<Long, List<TableMap>> mapAtividades){
        if(!mapAtividades.containsKey(idProcesso)) mapAtividades.put(idProcesso, buscarAtividadesPorProcesso(idProcesso));

        return mapAtividades.get(idProcesso);
    }

    private Integer buscarTipoItem(Long idItem){
        return getAcessoAoBanco().obterInteger("SELECT abm01tipo FROM abm01 WHERE abm01id = :idItem", Parametro.criar("idItem", idItem));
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
    private String buscarFieldPrecoItem(precoItem){

        switch(precoItem){
            case 0:
                return ", CAST(confComponente.abm0101json ->> 'custo' AS NUMERIC(18,2)) AS valorItem ";
                break;
            case 1:
                return ", confComponente.abm0101pmu AS valorItem ";
                break;
            case 2:
                return ", CAST(confComponente.abm0101json ->> 'maior_preco_unit' AS NUMERIC(18,2)) AS valorItem ";
                break;
            case 3:
                return ", CAST(confComponente.abm0101json ->> 'menor_preco_unit' AS NUMERIC(18,2)) AS valorItem ";
                break;
            case 4:
                return ", CAST(confComponente.abm0101json ->> 'ultimo_preco' AS NUMERIC(18,2)) AS valorItem ";
                break;
        }
    }
    private ordenar(List<TableMap> dados) {
        Collections.sort(dados, new Comparator<TableMap>() {
            @Override
            public int compare(TableMap  dado1, TableMap  dado2) {
                return dado1.getString("abp10codigo").compareTo(dado2.getString("abp10codigo"))
            }
        });
    }
}
