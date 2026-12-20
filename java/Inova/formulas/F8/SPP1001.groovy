package Inova.formulas.F8

import br.com.multitec.utils.collections.TableMap
import br.com.multitec.utils.dicdados.AttributeType
import sam.core.politica.OperacaoDeSeguranca
import sam.dto.cadastro.f8formula.ColunaF8
import sam.dto.cadastro.f8formula.RespostaDoF8
import sam.server.samdev.formula.FormulaBase
import sam.dicdados.FormulaTipo
import sam.server.samdev.utils.Parametro
import sam.server.samdev.utils.RequisicaoDoF8
import java.util.stream.Collectors

public class SPP1001 extends FormulaBase{

    @Override
    public FormulaTipo obterTipoFormula() { return FormulaTipo.F8 }

    @Override
    public void executar() {
        RequisicaoDoF8 requisicao = get("requisicao")
        List<Parametro> parametros = new ArrayList<Parametro>()
        List<ColunaF8> colunas = comporColunas()

        String whereFiltros = comporWhereFiltros(requisicao, parametros)
        String whereBusca = comporWhereBusca(requisicao, parametros)
        List<TableMap> dadosBase = comporDadosBase(whereFiltros, whereBusca, requisicao, parametros)

        put("resposta", new RespostaDoF8(0L, colunas, dadosBase));
    }

    private List<TableMap> comporDadosBase(String whereFiltros, String whereBusca, RequisicaoDoF8 requisicao, List<Parametro> parametros) {


        String sql = "SELECT bab01id AS id, plano.abb01num AS num_plano, aah01codigo, ordem.abb01num AS num_ordem, ordem.abb01data AS data_ordem, " +
                " bab01opp, bab01status, abp10codigo, abp10descr, "+
                " abm01codigo, abm01na, abp20bomcodigo, bab01lote, abe01codigo, abe01na, baa01descr "+
                " FROM Bab01 " +
                " INNER JOIN abb01 AS ordem ON ordem.abb01id = bab01central " +
                " INNER JOIN aah01 ON aah01id = ordem.abb01tipo " +
                " INNER  JOIN abp20 ON abp20id = bab01comp " +
                " INNER JOIN abm01 ON abm01id = abp20item " +
                " INNER JOIN abp10 ON abp10id = bab01proc " +
                " INNER JOIN bab0103 on bab0103op = bab01id " +
                " LEFT JOIN baa0101 on baa0101id = bab0103itempp " +
                " LEFT JOIN baa01 on baa01id = baa0101plano " +
                " LEFT JOIN abe01 ON abe01id = abb01ent " +
                " LEFT JOIN abb01 AS plano ON plano.abb01id = baa01central "+
                " WHERE TRUE " +
                whereBusca + whereFiltros + obterWherePadrao("Bab01") + " " +
                "ORDER BY plano.abb01num DESC, ordem.abb01num DESC"

        return getAcessoAoBanco().buscarListaDeTableMap(sql, true, requisicao.getPagina(), requisicao.getTamanhoDaPagina(), parametros.toArray(new Parametro[0]))
    }

    private String comporWhereFiltros(RequisicaoDoF8 requisicao, List<Parametro> parametros) {
        String where = ""

        if (requisicao.getFiltros() != null && requisicao.getFiltros().size() > 0) {
            corrigeFiltro(requisicao)

            if (requisicao.getFiltros().size() > 0) {
                where = " AND " + requisicao.getFiltros().stream()
                        .peek(filtro -> parametros.addAll(filtro.getParametros()))
                        .map(filtro -> filtro.getWhere()).collect(Collectors.joining(" AND "));
            }
        }

        return where
    }

    private void corrigeFiltro(RequisicaoDoF8 requisicao) {
        for(int i = 0; i < requisicao.getFiltros().size(); i++) {
            String identificador = requisicao.getFiltros().get(i).where

            if(identificador.contains("num_ordem")) requisicao.getFiltros().get(i).where = requisicao.getFiltros().get(i).where.replace("num_ordem", "ordem.abb01num")
            if(identificador.contains("num_plano")) requisicao.getFiltros().get(i).where = requisicao.getFiltros().get(i).where.replace("num_plano", "plano.abb01num")
            if(identificador.contains("data_ordem")) requisicao.getFiltros().get(i).where = requisicao.getFiltros().get(i).where.replace("data_ordem", "ordem.abb01data")
        }
    }

    private String comporWhereBusca(RequisicaoDoF8 requisicao, List<Parametro> parametros) {
        String where = ""

        if (requisicao.getBuscas().size() > 0) {
            corrigeBusca(requisicao)

            where = " AND (" + requisicao.getBuscas()
                    .stream().peek(filtro -> parametros.addAll(filtro.getParametros()))
                    .map(filtro -> filtro.getWhere()).collect(Collectors.joining(" OR ")) + ") ";
        }
        return where
    }

    private void corrigeBusca(RequisicaoDoF8 requisicao) {
        for(int i = 0; i < requisicao.getBuscas().size(); i++) {
            String identificador = requisicao.getBuscas().get(i).where

            if(identificador.contains("num_ordem")) requisicao.getBuscas().get(i).where = requisicao.getBuscas().get(i).where.replace("num_ordem", "ordem.abb01num::varchar")
            if(identificador.contains("num_plano")) requisicao.getBuscas().get(i).where = requisicao.getBuscas().get(i).where.replace("num_plano", "plano.abb01num::varchar")
            if(identificador.contains("data_ordem")) requisicao.getBuscas().get(i).where = requisicao.getBuscas().get(i).where.replace("data_ordem", "to_char(ordem.abb01data, 'DD/MM/YYYY')")
        }
    }

    private List<ColunaF8> comporColunas() {
        List<ColunaF8> colunas = new ArrayList<ColunaF8>()

        colunas.add(criarColunaCustom("abb01num", "Num Plano", "num_plano", AttributeType.INTEGER));
        colunas.add(criarColunaCustom("baa01descr", "Descr. Plano", null, null));
        colunas.add(criarColunaCustom("abp10codigo", "Processo", null, null));
        colunas.add(criarColunaCustom("abp10descr", "Descrição", null, null));
        colunas.add(criarColunaCustom("bab01lote", "Lote", null, null));
        colunas.add(criarColunaCustom("abm01codigo", "Produto", null, null));
        colunas.add(criarColunaCustom("abm01na", "Nome Abreviado", null, null));
        colunas.add(criarColunaCustom("abe01codigo", "Codigo Entidade", null, null));
        colunas.add(criarColunaCustom("abe01na", "Nome Entidade", null, null));
        colunas.add(criarColunaCustom("aah01codigo", "Tipo Doc O.P", null, null));
        colunas.add(criarColunaCustom("abb01num", "Num O.P", "num_ordem", AttributeType.INTEGER));
        colunas.add(criarColunaCustom("abb01data", "Data Ordem", "data_ordem", AttributeType.DATE));
        colunas.add(criarColunaCustom("bab01opp", "O.P Principal", null, null));
        colunas.add(criarColunaCustom("bab01status", "Status O.P", null, null));
        colunas.add(criarColunaCustom("baa01descr", "Descr. Plano", null, null));
        colunas.add(criarColunaCustom("abp20bomCodigo", "BOM", null, null));

        return colunas
    }

    private ColunaF8 criarColunaCustom(String campo, String legenda, String identificador, AttributeType tipo) {
        ColunaF8 coluna = ColunaF8.criarAPartirDaColunaDoSAM(campo)
        coluna.setLabel(legenda)

        if(identificador != null) {
            coluna.setIdentificadorUnicoDaColuna(identificador)
            coluna.setColunaSqlParaFiltro(identificador)
        }

        if(tipo != null) coluna.setType(tipo)

        return coluna
    }
}
//meta-sis-eyJ0aXBvIjoiZm9ybXVsYSIsImZvcm11bGF0aXBvIjoiMjUifQ==