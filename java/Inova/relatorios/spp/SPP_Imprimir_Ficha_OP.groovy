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
        List<Long> bab01s = getListLong("bab01s");

        if(bab01s == null || bab01s.size() == 0) interromper("Nenhuma ordem de produção informada para impressão da ficha.");

        List<TableMap> dados = buscarFichaPorIds(bab01s);

        if(dados == null || dados.size() == 0) interromper("Nenhuma ordem de produção encontrada para impressão da ficha.");

        return gerarPDF("SPP_Imprimir_Ficha_OP", dados);
    }
    private List<TableMap> buscarFichaPorIds(List<Long> bab01s){
        String sql = "SELECT DISTINCT bab01id, abb01ordem.abb01num AS numOrdem, CAST(abb01ordem.abb01num AS VARCHAR) AS bab01num, " +
                    "acabado.abm01codigo AS abm01codigo, acabado.abm01descr AS abm01descr, " +
                    "aah01codigo, CAST(abm0101json ->> 'versao' AS TEXT) AS versaoItem, " +
                    "bab01dtE AS bab01prevDtI, bab01qt, umuAcab.aam06codigo AS aam06codigo, " +
                    "bab01serie AS numSerie, bab01obs, aab10user, abe01nome AS nomeClienteOrdem " +
                    "FROM bab01 " +
                    "INNER JOIN abb01 AS abb01ordem ON abb01ordem.abb01id = bab01central " +
                    "LEFT JOIN aah01 ON aah01id = abb01ordem.abb01tipo " +
                    "LEFT JOIN aab10 ON aab10id = abb01ordem.abb01operUser " +
                    "INNER JOIN abp20 AS abp20acabado ON abp20acabado.abp20id = bab01comp " +
                    "INNER JOIN abm01 AS acabado ON acabado.abm01id = abp20acabado.abp20item " +
                    "INNER JOIN abm0101 ON abm0101item = abm01id "+
                    "LEFT JOIN aam06 AS umuAcab ON umuAcab.aam06id = acabado.abm01umu " +
                    "INNER JOIN bab0103 on bab0103op = bab01id " +
                    "INNER JOIN baa0101 on baa0101id = bab0103itempp " +
                    "INNER JOIN baa01 on baa01id = baa0101plano " +
                    "LEFT JOIN baa01011 ON baa01011pp = baa0101id "+
                    "LEFT JOIN eaa0103 ON eaa0103id = baa01011itemDoc "+
                    "LEFT JOIN eaa01 ON eaa01id = eaa0103doc "+
                    "LEFT JOIN abb01 AS abb01pedido ON abb01pedido.abb01id = eaa01central "+
                    "LEFT JOIN abe01 ON abe01id = abb01pedido.abb01ent " +
                    "WHERE bab01id IN (:bab01s) " +
                    "ORDER BY numOrdem, bab01id, bab01serie, acabado.abm01codigo, acabado.abm01descr, aah01codigo, " +
                    "versaoItem, bab01dtE, bab01qt, aam06codigo, bab01serie, bab01obs, aab10user, abe01nome";

        return getAcessoAoBanco().buscarListaDeTableMap(sql, Parametro.criar("bab01s", bab01s));
    }
}
//meta-sis-eyJkZXNjciI6IlNQUCAtIEltcHJpbWlyIEZpY2hhIE8uUCIsInRpcG8iOiJyZWxhdG9yaW8ifQ==
