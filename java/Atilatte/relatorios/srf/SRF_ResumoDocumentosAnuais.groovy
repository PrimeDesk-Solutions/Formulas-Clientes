package Atilatte.relatorios.srf

import br.com.multiorm.Query
import br.com.multitec.utils.collections.TableMap;
import sam.server.samdev.relatorio.RelatorioBase;
import sam.server.samdev.relatorio.DadosParaDownload
import sam.server.samdev.utils.Parametro
import br.com.multitec.utils.Utils
import sam.model.entities.aa.Aac10;
import java.time.LocalDate
import java.time.format.DateTimeFormatter;
import java.util.Map;
import java.util.HashMap;



public class SSRF_ResumoDocumentosAnuais extends RelatorioBase {
	@Override 
	public String getNomeTarefa() { 
		return "SRF Resumo Documentos Anuais "; 
	}
 	@Override 
	public Map<String, Object> criarValoresIniciais() {
		Map<String,Object> filtrosDefault = new HashMap()
        filtrosDefault.put("totalizar", true);
        filtrosDefault.put("liquido", true);
        filtrosDefault.put("numeroInicial", "000000001");
        filtrosDefault.put("numeroFinal", "999999999");
        filtrosDefault.put("impressao","0");
        filtrosDefault.put("resumo","0");
        filtrosDefault.put("resumoOperacao","0")
        return Utils.map("filtros", filtrosDefault);
	}
	@Override 
	public DadosParaDownload executar() {
        Integer numDocIni = getInteger("numeroInicial");
        Integer numDocFin = getInteger("numeroFinal");
        List<Long> idsTipoDoc = getListLong("tipo");
        List<Long> idsPcd = getListLong("pcd");
        Integer resumoOperacao = getInteger("resumoOperacao");
        List<Long> idsEntidades = getListLong("entidade");
        List<Long> representantes = getListLong("representantes");
        List<Long> idsMunicipios = getListLong("municipios");
        String campoFixo = getString("campoFixo");
        String campoLivre = getString("campoLivre");
        Integer ano = getInteger("ano");
        Boolean totalizar = getBoolean("totalizar");
        Boolean devolucao = getBoolean("liquido");
        Integer opcaoResumo = getInteger("resumo");
        Integer impressao = getInteger("impressao");
        Aac10 empresa = obterEmpresaAtiva();
        Long idEmpresa = empresa.aac10id;

        params.put("title","Resumo Por Entidade");
        params.put("totalizar",totalizar);
        params.put("empresa",empresa.aac10codigo+"-"+empresa.aac10na);

        
        if(campoLivre){
            params.put("campoFiltro",campoLivre);
        }else{
            params.put("campoFiltro",campoFixo);
        }

        if(campoFixo != null && campoLivre != null) interromper("Insira apenas um valor de campo por filtro")
        if(campoFixo == null && campoLivre == null) interromper("Informe o campo que será totalizado.")
        if(ano == null) interromper("Informe o ano.")

        // Notas do ano, já somadas por mês
        List<TableMap> valoresNotas = buscarValoresPorMes(false,campoFixo,campoLivre,numDocIni,numDocFin,idsTipoDoc,idsPcd,resumoOperacao,idsEntidades,
                representantes,idsMunicipios,ano,idEmpresa,opcaoResumo);

        // Devoluções feitas no ano, no mês em que ocorreram
        List<TableMap> valoresDevolucoes = devolucao ? buscarValoresPorMes(true,campoFixo,campoLivre,numDocIni,numDocFin,idsTipoDoc,idsPcd,resumoOperacao,idsEntidades,
                representantes,idsMunicipios,ano,idEmpresa,opcaoResumo) : new ArrayList<TableMap>();

        Map<Long, TableMap> linhas = new HashMap();
        for(valor in valoresNotas) somarMes(linhas,valor,1);
        for(valor in valoresDevolucoes) somarMes(linhas,valor,-1);

        if(linhas.isEmpty()) interromper("Não foram encontrados dados com os filtros selecionados.");

        String campoCodigo = opcaoResumo == 0 ? "abe01codigo" : "abm01codigo";
        List<TableMap> dados = new ArrayList(linhas.values());
        dados.sort{ linhaA, linhaB -> (linhaA.getString(campoCodigo) ?: "") <=> (linhaB.getString(campoCodigo) ?: "") }

       if(opcaoResumo == 0){
            params.put("title","Resumo por Entidades");
            if (impressao == 1) return gerarXLSX("SRF_ResumoAnualPorEntidade(Excel)",dados);
            return gerarPDF("SRF_ResumoAnualPorEntidade(PDF)",dados);
        }else{
            params.put("title","Resumo por Itens");
            if (impressao == 1) return gerarXLSX("SRF_ResumoAnualPorItens(Excel)",dados);
            return gerarPDF("SRF_ResumoAnualPorItens(PDF)",dados)
        }

        
        
	}
    // Acumula o valor no mês e no total da linha (entidade ou item)
    private void somarMes(Map<Long, TableMap> linhas, TableMap valor, Integer sinal){
        Long idFiltro = valor.getLong("idFiltro");
        TableMap linha = linhas.get(idFiltro);

        if(linha == null){
            linha = new TableMap();
            linha.putAll(valor);
            for(int i = 1; i <= 12; i++) linha.put("valor"+i, new BigDecimal(0));
            linha.put("total", new BigDecimal(0));
            linhas.put(idFiltro, linha);
        }

        String campoMes = "valor" + valor.getInteger("mes");
        BigDecimal vlr = valor.getBigDecimal_Zero("valorMes") * sinal;
        linha.put(campoMes, linha.getBigDecimal_Zero(campoMes) + vlr);
        linha.put("total", linha.getBigDecimal_Zero("total") + vlr);
    }

    private List<TableMap> buscarValoresPorMes(boolean devolucoes,String campoFixo,String campoLivre,Integer numDocIni,Integer numDocFin,List<Long> idsTipoDoc,List<Long> idsPcd,Integer resumoOperacao,
        List<Long> idsEntidades,List<Long> representantes,List<Long> idsMunicipios,Integer ano,Long idEmpresa,Integer opcaoResumo){

        // Filtros da nota. Nas devoluções valem para a nota de origem, e não para a nota de devolução
        String whereNota = "and nota.eaa01clasDoc = 1 " +
                "and nota.eaa01cancData is null " +
                "and nota.eaa01nfestat <> 5 " +
                "and nota.eaa01gc = :idEmpresa " +
                (resumoOperacao == 1 ? "and nota.eaa01esMov = 1 " : "and nota.eaa01esMov = 0 ") +
                (numDocIni != null ? "and abb01nota.abb01num >= :numDocIni " : "") +
                (numDocFin != null ? "and abb01nota.abb01num <= :numDocFin " : "") +
                (idsTipoDoc != null && idsTipoDoc.size() > 0 ? "and abb01nota.abb01tipo in (:idsTipoDoc) " : "") +
                (idsPcd != null && idsPcd.size() > 0 ? "and nota.eaa01pcd in (:idsPcd) " : "") +
                (representantes != null && representantes.size() > 0 ? "and (nota.eaa01rep0 in (:representantes) or nota.eaa01rep1 in (:representantes) or nota.eaa01rep2 in (:representantes) or nota.eaa01rep3 in (:representantes) or nota.eaa01rep4 in (:representantes)) " : "");

        String whereEntidade = idsEntidades != null && idsEntidades.size() > 0 ? "and abe01id in (:idsEntidades) " : "";
        String whereMunicipios = idsMunicipios != null && idsMunicipios.size() > 0 ? "and exists (select 1 from abe0101 where abe0101ent = abe01id and abe0101principal = 1 and abe0101municipio in (:idsMunicipios)) " : "";

        String campoValor = campoFixo != null ? "eaa0103."+buscarNomeCampoFixo(campoFixo) : "cast(eaa0103.eaa0103json ->> '"+campoLivre.replace("'","''")+"' as numeric(18,2))";
        String camposResumo = opcaoResumo == 0 ? "abe01id, abe01codigo, abe01na " : "abm01id, abm01codigo, abm01descr ";
        String idResumo = opcaoResumo == 0 ? "abe01id" : "abm01id";
        String tabela = devolucoes ? "doc" : "nota";

        String sql = "select "+idResumo+" as idFiltro, "+camposResumo+", " +
                "cast(extract(month from abb01"+tabela+".abb01data) as integer) as mes, " +
                "cast(sum("+campoValor+") as numeric(18,2)) as valorMes " +
                "from eaa01 as "+tabela+" " +
                "inner join abb01 as abb01"+tabela+" on abb01"+tabela+".abb01id = "+tabela+".eaa01central " +
                "inner join eaa0103 on eaa0103doc = "+tabela+".eaa01id " +
                "inner join abm01 on abm01id = eaa0103item " +
                "inner join abe01 on abe01id = abb01"+tabela+".abb01ent " +
                "where extract(year from abb01"+tabela+".abb01data) = :ano ";

        if(devolucoes){
            sql += "and doc.eaa01clasDoc = 1 " +
                    "and doc.eaa01cancData is null " +
                    "and doc.eaa01nfestat <> 5 " +
                    "and doc.eaa01gc = :idEmpresa " +
                    (resumoOperacao == 1 ? "and doc.eaa01esMov = 0 " : "and doc.eaa01esMov = 1 ") +
                    // exists, para o item devolvido somar uma vez só mesmo ligado a mais de uma nota
                    "and exists (select 1 from eaa01033 " +
                    "inner join eaa0103 as itemnota on itemnota.eaa0103id = eaa01033itemdoc " +
                    "inner join eaa01 as nota on nota.eaa01id = itemnota.eaa0103doc " +
                    "inner join abb01 as abb01nota on abb01nota.abb01id = nota.eaa01central " +
                    "where eaa01033item = eaa0103.eaa0103id " +
                    "and (eaa01033qtComl > 0 or eaa01033qtUso > 0) " +
                    whereNota + ") ";
        }else{
            sql += whereNota;
        }

        sql += whereEntidade +
                whereMunicipios +
                "group by "+camposResumo+", extract(month from abb01"+tabela+".abb01data) ";

        return getAcessoAoBanco().buscarListaDeTableMap(sql,
                Parametro.criar("ano",ano),
                Parametro.criar("idEmpresa",idEmpresa),
                numDocIni != null ? Parametro.criar("numDocIni",numDocIni) : null,
                numDocFin != null ? Parametro.criar("numDocFin",numDocFin) : null,
                idsTipoDoc != null && idsTipoDoc.size() > 0 ? Parametro.criar("idsTipoDoc",idsTipoDoc) : null,
                idsPcd != null && idsPcd.size() > 0 ? Parametro.criar("idsPcd",idsPcd) : null,
                representantes != null && representantes.size() > 0 ? Parametro.criar("representantes",representantes) : null,
                idsEntidades != null && idsEntidades.size() > 0 ? Parametro.criar("idsEntidades",idsEntidades) : null,
                idsMunicipios != null && idsMunicipios.size() > 0 ? Parametro.criar("idsMunicipios",idsMunicipios) : null);
    }

        private String buscarNomeCampoFixo(String campoFixo){
            switch(campoFixo){
                case "Qtde. de Uso":
                    return "eaa0103qtuso";
                    break;
                case "Qtde. Comercial": 
                    return "eaa0103qtcoml";
                    break;
                case "Preço Unitário":
                    return "eaa0103unit";
                    break;
                case "Total do Item":
                    return "eaa0103total";
                    break;
                case "Total Documento":
                    return "eaa0103totdoc";
                    break;
                case "Total Financeiro":
                    return "eaa0103totfinanc";
                    break;
                default:
                    return null;
                    break

            }
        }
}
//meta-sis-eyJkZXNjciI6IlNSRiBSZXN1bW8gRG9jdW1lbnRvcyBBbnVhaXMgIiwidGlwbyI6InJlbGF0b3JpbyJ9