package Inova.relatorios.spp;

import br.com.multitec.utils.collections.TableMap;
import sam.server.samdev.relatorio.RelatorioBase;
import sam.server.samdev.relatorio.DadosParaDownload
import sam.server.samdev.utils.Parametro;

import java.util.Map;
import java.util.HashMap;

public class SPP_Imprimir_Ficha_OP extends RelatorioBase {
    @Override
    public String getNomeTarefa() {
        return "SPP - Imprimir Ficha O.P";
    }
    @Override
    public Map<String, Object> criarValoresIniciais() {
        Map<String, Object> filtrosDefault = new HashMap<>();
        return filtrosDefault;
    }
    @Override
    public DadosParaDownload executar() {
        List<Long> baa01s = getListLong("baa01s");

        if(baa01s == null || baa01s.size() == 0) interromper("Nenhum plano de produção informado para impressão da ficha.");

        List<TableMap> dados = buscarFichaPorIds(baa01s);

        if(dados == null || dados.size() == 0) interromper("Nenhuma ordem de produção encontrada para impressão da ficha.");

        for(TableMap dado : dados){
            String numPlano = dado.getString("numPlano");
            String qtdAux = String.valueOf(dado.getBigDecimal_Zero("baa0101nb").intValue());
            String nomeCliente = dado.getString("nomeClienteOrdem") != null ? dado.getString("nomeClienteOrdem").toUpperCase() : "";

            if(!nomeCliente.startsWith("TREETECH") && !nomeCliente.contains("TREETECH") ) dado.put("numSerie", buscarNumeroSerie(numPlano, qtdAux));
            dado.put("aab10user", obterUsuarioLogado().getAab10user())
        }

        return gerarPDF("SPP_Imprimir_Ficha_OP", dados);
    }
    private List<TableMap> buscarFichaPorIds(List<Long> baa01s){
        String sql = "SELECT baa01id,acabado.abm01codigo AS abm01codigo, acabado.abm01na AS abm01descr,  " +
                "aah01codigo, CAST(abm0101json ->> 'versao' AS TEXT) AS versaoItem,  " +
                "baa0101opDtE AS dataPrevistaEntrega, baa0101nb, umuAcab.aam06codigo AS aam06codigo,  " +
                "baa01obs, aab10user, abe01na AS nomeClienteOrdem, abb01plano.abb01num AS numPlano  " +
                "FROM baa01  " +
                "INNER JOIN baa0101 on baa0101plano = baa01id  " +
                "INNER JOIN abb01 AS abb01plano ON abb01plano.abb01id = baa01central  " +
                "LEFT JOIN aah01 ON aah01id = abb01plano.abb01tipo  " +
                "LEFT JOIN aab10 ON aab10id = abb01plano.abb01operUser  " +
                "INNER JOIN abp20 AS abp20acabado ON abp20acabado.abp20id = baa0101comp  " +
                "INNER JOIN abm01 AS acabado ON acabado.abm01id = abp20acabado.abp20item  " +
                "INNER JOIN abm0101 ON abm0101item = abm01id " +
                "LEFT JOIN aam06 AS umuAcab ON umuAcab.aam06id = acabado.abm01umu  " +
                "LEFT JOIN abe01 ON abe01id = baa0101opEnt  " +
                "WHERE baa01id IN (:baa01s) " +
                "ORDER BY numPlano";

        return getAcessoAoBanco().buscarListaDeTableMap(sql, Parametro.criar("baa01s", baa01s));
    }
    private String buscarNumeroSerie(String numOpAux, String qtdAux){
        String serie = "";
        String numOpAuxIni;
        String numOpAuxFin;

        if(numOpAux.size() <= 4) numOpAux = "0" + numOpAux;

        if(qtdAux.size() == 1){
            numOpAuxFin = numOpAux + "00" + qtdAux;
        }else if(qtdAux.size() == 2){
            numOpAuxFin = numOpAux + "0" + qtdAux;
        }else{
            numOpAuxFin = numOpAux + qtdAux;
        }

        numOpAuxIni = numOpAux + "001";

        serie = numOpAuxIni + " A " + numOpAuxFin;

        return "1".equals(qtdAux) ? numOpAuxIni : serie;
    }
}
//meta-sis-eyJkZXNjciI6IlNQUCAtIEltcHJpbWlyIEZpY2hhIE8uUCIsInRpcG8iOiJyZWxhdG9yaW8ifQ==
//meta-sis-eyJkZXNjciI6IlNQUCAtIEltcHJpbWlyIEZpY2hhIE8uUCIsInRpcG8iOiJyZWxhdG9yaW8ifQ==