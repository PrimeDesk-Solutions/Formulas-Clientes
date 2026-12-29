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
    // Composição a abrir para um produto (P): a informada no componente; sem ela, a fórmula 1 (abp20bomcodigo = '1') ativa do produto
    private static final String SQL_COMPOSICAO_ABRIR =
            " CASE WHEN abm01tipo = 1 THEN COALESCE(abp20011composicao, " +
            "   (SELECT f1.abp20id FROM abp20 AS f1 WHERE f1.abp20item = abm01id AND f1.abp20bomcodigo = '1' AND f1.abp20di IS NULL ORDER BY f1.abp20id LIMIT 1)) " +
            " END AS idComposicaoAbrir, ";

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

        // Importante: o TableMapDataSource lê cada sub-datasource em sequência e para na primeira linha com "key" diferente,
        // por isso todas as listas abaixo são montadas agrupadas por composição, na mesma ordem de listComposicoes
        for(tmComposicao in listComposicoes ){
            Long idComposicao = tmComposicao.getLong("abp20id");
            tmComposicao.put("key",idComposicao);
            tmComposicao.put("quantidade",quantidade)

            List<TableMap> recursos = buscarRecursos(idComposicao);
            Map<String, TableMap> processosDaComposicao = new TreeMap<>(); // Todos os processos da estrutura (principal e subcomposições), por código

            for(processoPrincipal in buscarProcessosComposicao(idComposicao)){
                String codProcesso = processoPrincipal.getString("abp10codigo");
                String processo = codProcesso + " " + processoPrincipal.getString("abp10descr");
                processosDaComposicao.putIfAbsent(codProcesso, processoPrincipal);

                for(componente in buscarComponentesProcesso(processoPrincipal.getLong("abp2001id"))){
                    adicionarComponente(processosComponentesGeral, componente, 0, processo, idComposicao);
                    explodirComposicao(componente, codProcesso, 1, processo, idComposicao, processosComponentesGeral, processosDaComposicao, [idComposicao] as Set);
                }
            }

            for(processoEstrutura in processosDaComposicao.values()){
                comporProcessos(processoEstrutura, listProcessos, idComposicao);
            }

            for(processo in listProcessos.findAll { it.getLong("key") == idComposicao }){
                for(atividade in buscarAtividadesPorProcesso(processo.getLong("abp10id"))){
                    atividade.put("key", idComposicao);
                    listAtividades.add(atividade);
                }
            }

            for(recurso in recursos){
                recurso.put("key",idComposicao);
                tmRecurso.add(recurso)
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

        String sql = " SELECT abm01id,abm01codigo AS codProd, abm01descr AS descrProd,umu.aam06codigo AS umu, umv.aam06codigo AS umv, abp20id,abp20bomcodigo AS formula,abp20bomdtcria AS dtFormula, "+
                " abp20bomnumrev AS numRevisao, abp20bomdtrev AS dtRevisao, abp20di AS dtInativacao, abp20det "+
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

    private void adicionarComponente(List<TableMap> componentes, TableMap componente, Integer nivel, String processo, Long idComposicao){
        componente.put("tipoLinha", "C");
        componente.put("nivel", nivel);
        componente.put("processo", processo); // Agrupamento do sub-relatório: sempre o processo da composição principal
        componente.put("key", idComposicao);
        componentes.add(componente);
    }

    // Abre a composição do produto (P) e, recursivamente, a dos produtos dentro dela (N = 1, 2, 3...), como no sistema antigo.
    // Composição aberta: a informada no componente (abp20011composicao) ou, se não houver, a fórmula 1 do produto (ver buscarComponentesProcesso)
    private void explodirComposicao(TableMap componentePai, String codProcessoPai, Integer nivel, String processo, Long idComposicao,
                                    List<TableMap> componentes, Map<String, TableMap> processosDaComposicao, Set<Long> composicoesAbertas){
        Long idSubComposicao = componentePai.getLong("idComposicaoAbrir");
        if(idSubComposicao == null || composicoesAbertas.contains(idSubComposicao)) return; // Evita laço se a estrutura referenciar a si mesma

        Set<Long> abertas = new HashSet<>(composicoesAbertas);
        abertas.add(idSubComposicao);

        boolean abriu = false;
        for(processoSub in buscarProcessosComposicao(idSubComposicao)){
            String codProcessoSub = processoSub.getString("abp10codigo");
            processosDaComposicao.putIfAbsent(codProcessoSub, processoSub);

            List<TableMap> componentesSub = buscarComponentesProcesso(processoSub.getLong("abp2001id"));
            if(componentesSub.isEmpty()) continue;

            // Cabeçalho do processo da subcomposição só quando é diferente do processo do produto que está sendo aberto
            if(codProcessoSub != codProcessoPai){
                TableMap cabecalho = new TableMap();
                cabecalho.put("tipoLinha", "H");
                cabecalho.put("nivel", nivel);
                cabecalho.put("descrLinha", codProcessoSub + " " + processoSub.getString("abp10descr"));
                cabecalho.put("processo", processo);
                cabecalho.put("key", idComposicao);
                componentes.add(cabecalho);
            }

            for(componenteSub in componentesSub){
                adicionarComponente(componentes, componenteSub, nivel, processo, idComposicao);
                explodirComposicao(componenteSub, codProcessoSub, nivel + 1, processo, idComposicao, componentes, processosDaComposicao, abertas);
            }
            abriu = true;
        }

        if(abriu){
            // Linha em branco ao fim de cada subcomposição aberta
            TableMap espaco = new TableMap();
            espaco.put("tipoLinha", "S");
            espaco.put("processo", processo);
            espaco.put("key", idComposicao);
            componentes.add(espaco);
        }
    }

    private void comporProcessos(TableMap processoComposicao, List<TableMap> listProcessos, Long idComposicao){
        TableMap processo = new TableMap();
        processo.put("abp10id", processoComposicao.getLong("abp10id"));
        processo.put("abp10codigo", processoComposicao.getString("abp10codigo"));
        processo.put("abp10descr", processoComposicao.getString("abp10descr"));
        processo.put("centroCusto", processoComposicao.getString("abb11codigo"));
        processo.put("key", idComposicao);
        listProcessos.add(processo);
    }

    private List<TableMap> buscarProcessosComposicao(Long idComposicao){
        String sql = " SELECT abp2001id, abp2001seq, abp10id, abp10codigo, abp10descr, abb11codigo "+
                " FROM abp2001  "+
                " INNER JOIN abp10 on abp10id = abp2001proc  "+
                " LEFT JOIN abb11 ON abb11id = abp10depto "+
                " WHERE abp2001comp = :idComposicao " +
                " ORDER BY abp2001seq ";

        Parametro p1 = Parametro.criar("idComposicao",idComposicao);

        return getAcessoAoBanco().buscarListaDeTableMap(sql,p1);

    }

    private List<TableMap> buscarComponentesProcesso(Long idProcesso){
        String sql = " SELECT abp20011id, abm01tipo, abm01id, abm01codigo, abm01na, abp20011composicao, " +
                SQL_COMPOSICAO_ABRIR +
                " aam06codigo, abp20011qt, abp20011det, "+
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

    private buscarAtividadesPorProcesso(Long idProcesso ){
        String sql = " SELECT abp1001seq, abp1001seqant, abp01codigo, abp01descr, abp10codigo, abp10descr, abp1001minativ AS tempo, abp1001minsetup AS tempoSetup "+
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

        for(tmComposicao in listComposicoes){
            Long idComposicao = tmComposicao.getLong("abp20id");
            String mpsComp = obterSiglaTipoItem(buscarTipoItem(tmComposicao.getLong("abm01id")));
            List<TableMap> processosComposicaoPrincipal = buscarProcessosComposicao(idComposicao);

            for(processoPrincipal in processosComposicaoPrincipal){
                List<TableMap> componentesPrincipais = buscarComponentesProcessoExcel(processoPrincipal.getLong("abp2001id"));

                for(componentePrincipal in componentesPrincipais){
                    adicionarRegistrosExcel(registros, tmComposicao, mpsComp, componentePrincipal, quantidade);
                    explodirComposicaoExcel(registros, tmComposicao, mpsComp, componentePrincipal, quantidade, [idComposicao] as Set);
                }
            }
        }

        return registros;
    }

    // Mesma regra do PDF: abre recursivamente a composição de cada produto (P)
    private void explodirComposicaoExcel(List<TableMap> registros, TableMap composicao, String mpsComp, TableMap componentePai, Integer quantidade, Set<Long> composicoesAbertas){
        Long idSubComposicao = componentePai.getLong("idComposicaoAbrir");
        if(idSubComposicao == null || composicoesAbertas.contains(idSubComposicao)) return;

        Set<Long> abertas = new HashSet<>(composicoesAbertas);
        abertas.add(idSubComposicao);

        for(processoSub in buscarProcessosComposicao(idSubComposicao)){
            for(componenteSub in buscarComponentesProcessoExcel(processoSub.getLong("abp2001id"))){
                adicionarRegistrosExcel(registros, composicao, mpsComp, componenteSub, quantidade);
                explodirComposicaoExcel(registros, composicao, mpsComp, componenteSub, quantidade, abertas);
            }
        }
    }

    private void adicionarRegistrosExcel(List<TableMap> registros, TableMap composicao, String mpsComp, TableMap componente, Integer quantidade){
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

        registro.put("procProdutivo", componente.getString("abp10codigo"));
        registro.put("descrProcProdutivo", componente.getString("abp10descr"));

        // Atividades não são impressas no Excel: uma linha por componente (antes o componente se repetia para cada atividade do processo)
        registros.add(registro);
    }

    private List<TableMap> buscarComponentesProcessoExcel(Long idProcesso){
        String sql = " SELECT abm01id, abm01tipo, abm01codigo, abm01na, abp10codigo, abp10descr, aam06codigo, abp20011perda AS perda, abp20011qt AS qtd, abp20011seq AS seq, " +
                SQL_COMPOSICAO_ABRIR + " abp20011composicao "+
                " FROM abp20011 "+
                " INNER JOIN abp2001 ON abp2001id = abp20011proc "+
                " INNER JOIN abp10 ON abp10id = abp2001proc "+
                " INNER JOIN abm01 ON abm01id = abp20011item "+
                " LEFT JOIN aam06 ON aam06id = abm01umu "+
                " WHERE abp20011proc = :idProcesso " +
                " ORDER BY abp20011seq ";

        return getAcessoAoBanco().buscarListaDeTableMap(sql, Parametro.criar("idProcesso", idProcesso));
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
}
//meta-sis-eyJkZXNjciI6IlNQUCAtIEZpY2hhIERlIEVuZ2VuaGFyaWEgZGUgUHJvZHV0b3MiLCJ0aXBvIjoicmVsYXRvcmlvIn0=