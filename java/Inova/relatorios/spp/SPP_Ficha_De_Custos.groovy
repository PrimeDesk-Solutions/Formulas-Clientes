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
            Long idComposicao = tmComposicao.getLong("abp20id");
            tmComposicao.put("key",idComposicao);
            tmComposicao.put("quantidade",quantidade)

            List<TableMap> processos = buscarProcessos(idComposicao);
            List<TableMap> atividades = buscarAtividades(idComposicao);
            List<TableMap> recursos = buscarRecursos(idComposicao);

            tmComposicao.put("campoPreco", nomeCampoPreco);
            if(!chkPrecoItem) tmComposicao.put("campoPreco", "Nenhum");

            for(processo in processos){
                processo.put("key", idComposicao);

                listProcessos.add(processo);
            }

            List<TableMap> componentesComposicao = new ArrayList<>();
            BigDecimal totComponentes = montarComponentesComposicao(componentesComposicao, idComposicao, quantidade, optionPrecoItem, dtPrecoItem, campoPrecoItem, mapValorItem);
            tmComponentes.addAll(componentesComposicao);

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
                " INNER JOIN abm0101 ON abm0101item = abm01id AND abm0101empresa = :idEmpresa "+
                " LEFT JOIN abm13 ON abm13id = abm0101comercial "+
                " LEFT JOIN aam06 AS umv ON umv.aam06id = abm13umv "+
                " WHERE TRUE " +
                whereItens +
                whereFormula +
                whereDI +
                " ORDER BY abm01codigo, abp20bomcodigo";

        return getAcessoAoBanco().buscarListaDeTableMap(sql,parametroItens, parametroFormulaIni, parametroFormulaFin, Parametro.criar("idEmpresa", obterEmpresaAtiva().aac10id))
    }

    private List<TableMap> buscarProcessos(Long idComposicao){
        String sql = "SELECT abp10codigo, abp10descr FROM abp2001 INNER JOIN abp10 ON abp10id = abp2001proc WHERE abp2001comp = :idComposicao ORDER BY abp10codigo";
        return getAcessoAoBanco().buscarListaDeTableMap(sql, Parametro.criar("idComposicao", idComposicao));
    }

    // Monta os componentes da composição, abrindo (em todos os níveis) a composição de cada produto (P) que tenha composição informada.
    // Retorna o custo dos componentes: um P aberto entra pela soma dos seus componentes, e não pelo preço gravado no item.
    private BigDecimal montarComponentesComposicao(List<TableMap> destino, Long idComposicao, BigDecimal quantidade, Integer optionPrecoItem, LocalDate dtPrecoItem, String campoPrecoItem, Map<Long, BigDecimal> mapValorItem){
        Map<String, BigDecimal> mapTotalProcesso = new HashMap<>();
        Set<Long> composicoesAbertas = new HashSet<>();
        composicoesAbertas.add(idComposicao);

        BigDecimal custoTotal = adicionarComponentesComposicao(destino, idComposicao, idComposicao, 0, quantidade, quantidade, optionPrecoItem, dtPrecoItem, campoPrecoItem, mapValorItem, mapTotalProcesso, composicoesAbertas);

        // (%) = participação do item no custo total da composição
        for(componente in destino){
            BigDecimal percentual = custoTotal.compareTo(BigDecimal.ZERO) != 0 ? (componente.getBigDecimal_Zero("totalItem") * 100).divide(custoTotal, 6, BigDecimal.ROUND_HALF_UP) : BigDecimal.ZERO;
            componente.put("percentual", percentual);
        }

        return custoTotal;
    }

    private BigDecimal adicionarComponentesComposicao(List<TableMap> destino, Long idComposicao, Long idComposicaoComponente, Integer nivel, BigDecimal qtdPai, BigDecimal quantidade, Integer optionPrecoItem, LocalDate dtPrecoItem, String campoPrecoItem, Map<Long, BigDecimal> mapValorItem, Map<String, BigDecimal> mapTotalProcesso, Set<Long> composicoesAbertas){
        BigDecimal custo = BigDecimal.ZERO;

        for(processo in buscarProcessosComposicao(idComposicaoComponente)){
            for(componente in buscarComponentesProcesso(processo.getLong("abp2001id"))){
                componente.put("nivel", nivel);
                preencherValoresComponente(componente, idComposicao, idComposicaoComponente, qtdPai, quantidade, optionPrecoItem, dtPrecoItem, campoPrecoItem, mapValorItem, mapTotalProcesso);
                destino.add(componente);

                Integer tipoItem = componente.getInteger("abm01tipo");
                Long idComposicaoItem = componente.getLong("abp20011composicao");
                boolean abrirComposicao = tipoItem != null && tipoItem.equals(1) && idComposicaoItem != null && !composicoesAbertas.contains(idComposicaoItem);

                if(abrirComposicao){
                    BigDecimal qtdItem = componente.getBigDecimal_Zero("qtdFinal");
                    int qtdLinhasAntes = destino.size();

                    composicoesAbertas.add(idComposicaoItem);
                    BigDecimal custoItem = adicionarComponentesComposicao(destino, idComposicao, idComposicaoItem, nivel + 1, qtdItem, quantidade, optionPrecoItem, dtPrecoItem, campoPrecoItem, mapValorItem, mapTotalProcesso, composicoesAbertas);
                    composicoesAbertas.remove(idComposicaoItem);

                    if(destino.size() > qtdLinhasAntes){
                        // P aberto: o custo vem dos componentes (que entram no total); a linha do P mostra o custo apurado, sem entrar no total
                        componente.put("valorItem", !isItemTerceiro(componente) && qtdItem.compareTo(BigDecimal.ZERO) != 0 ? custoItem.divide(qtdItem, 6, BigDecimal.ROUND_HALF_UP) : BigDecimal.ZERO);
                        componente.put("totalItem", isItemTerceiro(componente) ? BigDecimal.ZERO : custoItem);
                        componente.put("entraNoTotal", false);
                        custo = custo + custoItem;
                        continue;
                    }
                    // Composição sem componentes: mantém o preço do próprio item
                }

                componente.put("entraNoTotal", true);
                custo = custo + componente.getBigDecimal_Zero("totalItem");
            }
        }

        return custo;
    }

    private List<TableMap> buscarProcessosComposicao(Long idComposicao){
        String sql = " SELECT abp2001id, abp10id, abp10codigo, abp10descr "+
                " FROM abp2001 "+
                " INNER JOIN abp10 ON abp10id = abp2001proc "+
                " WHERE abp2001comp = :idComposicao " +
                " ORDER BY abp2001seq ";

        return getAcessoAoBanco().buscarListaDeTableMap(sql, Parametro.criar("idComposicao", idComposicao));
    }

    private List<TableMap> buscarComponentesProcesso(Long idProcesso){
        String sql = " SELECT abm01id, abm01tipo, abm01codigo, abm01na, abp10codigo, abp10descr, aam06codigo, abp20011perda AS perda, abp20011qt AS qtd, abp20011det, abp20011seq AS seq, abp20011composicao, abm0101itemTerc, "+
                " CASE WHEN abm01tipo = 0 THEN 'M' WHEN abm01tipo = 1 THEN 'P' WHEN abm01tipo = 2 THEN 'Merc' ELSE 'Serv' END AS tipoItem " +
                " FROM abp20011 "+
                " INNER JOIN abp2001 ON abp2001id = abp20011proc "+
                " INNER JOIN abp10 ON abp10id = abp2001proc "+
                " INNER JOIN abm01 ON abm01id = abp20011item "+
                " LEFT JOIN abm0101 ON abm0101item = abm01id AND abm0101empresa = :idEmpresa "+
                " LEFT JOIN aam06 ON aam06id = abm01umu "+
                " WHERE abp20011proc = :idProcesso " +
                " ORDER BY abp20011seq ";

        return getAcessoAoBanco().buscarListaDeTableMap(sql, Parametro.criar("idProcesso", idProcesso), Parametro.criar("idEmpresa", obterEmpresaAtiva().aac10id));
    }

    // qtdPai: quantidade do item dono da composição (no nível 0 é a quantidade do relatório; nos níveis abaixo, a quantidade final do produto P aberto)
    private void preencherValoresComponente(TableMap componente, Long idComposicao, Long idComposicaoComponente, BigDecimal qtdPai, BigDecimal quantidade, Integer optionPrecoItem, LocalDate dtPrecoItem, String campoPrecoItem, Map<Long, BigDecimal> mapValorItem, Map<String, BigDecimal> mapTotalProcesso){
        String codProcesso = componente.getString("abp10codigo");
        String chaveProcesso = idComposicaoComponente.toString() + "/" + codProcesso;
        if(!mapTotalProcesso.containsKey(chaveProcesso)) mapTotalProcesso.put(chaveProcesso, obterTotalGeralPorProcesso(idComposicaoComponente, codProcesso));

        Long idItem = componente.getLong("abm01id");
        // Item de terceiro: não tem custo, o unitário é sempre zero
        BigDecimal valorItem = isItemTerceiro(componente) ? BigDecimal.ZERO : buscarValorItem(idItem, optionPrecoItem, dtPrecoItem, campoPrecoItem, mapValorItem);

        componente.put("valorItem", valorItem);
        componente.put("key", idComposicao);
        componente.put("qtdFinal", componente.getBigDecimal_Zero("qtd") * qtdPai);
        componente.put("totalItem", componente.getBigDecimal_Zero("valorItem") * componente.getBigDecimal_Zero("qtdFinal"));
        // Total de quantidade do processo multiplicado pela quantidade do pai, para o (%) de quantidade do relatório sem preço
        BigDecimal totalProcesso = mapTotalProcesso.get(chaveProcesso);
        componente.put("totalProcesso", totalProcesso != null ? totalProcesso * qtdPai : null);
    }

    private boolean isItemTerceiro(TableMap componente){
        Integer itemTerc = componente.getInteger("abm0101itemTerc");
        return itemTerc != null && itemTerc.equals(1);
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
    // os componentes da composição desse produto, com a mesma lógica (e os mesmos valores) do PDF
    private List<TableMap> montarRegistrosExcel(List<Long> idsItens, Integer formulaIni, Integer formulaFin, BigDecimal quantidade, Integer optionPrecoItem, LocalDate dtPrecoItem, String campoPrecoItem, Map<Long, BigDecimal> mapValorItem){
        List<TableMap> registros = new ArrayList<>();
        List<TableMap> listComposicoes = buscarComposicoes(idsItens, formulaIni, formulaFin);

        for(tmComposicao in listComposicoes){
            List<TableMap> componentes = new ArrayList<>();
            montarComponentesComposicao(componentes, tmComposicao.getLong("abp20id"), quantidade, optionPrecoItem, dtPrecoItem, campoPrecoItem, mapValorItem);

            for(componente in componentes){
                adicionarRegistrosExcel(registros, tmComposicao, componente, campoPrecoItem);
            }
        }

        return registros;
    }

    private void adicionarRegistrosExcel(List<TableMap> registros, TableMap composicao, TableMap componente, String campoPrecoItem){
        Integer tipoComposicao = composicao.getInteger("abm01tipo");
        Integer tipoComponente = componente.getInteger("abm01tipo");
        BigDecimal valorItem = campoPrecoItem ? componente.getBigDecimal("valorItem") : null; // "Nenhum" preço selecionado: preço em branco
        BigDecimal qtdFinal = componente.getBigDecimal_Zero("qtdFinal");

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
        registro.put("totalItem", valorItem != null ? componente.getBigDecimal_Zero("totalItem") : BigDecimal.ZERO); // item sem preço (ou "Nenhum" preço selecionado): preço em branco e total zero
        registro.put("percentual", componente.getBigDecimal("percentual"));

        registro.put("procProdutivo", componente.getString("abp10codigo"));
        registro.put("descrProcProdutivo", componente.getString("abp10descr"));

        // Atividades não são impressas no Excel: uma linha por componente (antes o componente se repetia para cada atividade do processo)
        registros.add(registro);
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
        String sql = "SELECT CAST(abm0101json ->> '" + campoPrecoItem + "' AS NUMERIC(18,6)) AS valorItem " + " FROM abm0101 WHERE abm0101item = :idItem AND abm0101empresa = :idEmpresa";

        return getAcessoAoBanco().obterBigDecimal(sql, Parametro.criar("idItem", idItem), Parametro.criar("idEmpresa", obterEmpresaAtiva().aac10id));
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
//meta-sis-eyJkZXNjciI6IlNQUCAtIEZpY2hhIEN1c3RvcyIsInRpcG8iOiJyZWxhdG9yaW8ifQ==