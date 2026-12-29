package PrimeDesk.relatorios.scf;

import br.com.multitec.utils.collections.TableMap;
import sam.model.entities.aa.Aac10;
import sam.server.samdev.relatorio.DadosParaDownload;
import sam.server.samdev.relatorio.RelatorioBase;
import sam.server.samdev.utils.Parametro;

public class SCF_Impressao_Movimento extends RelatorioBase {
    @Override
    public String getNomeTarefa() {
        return "SCF - Impressão Movimento Financeiro";
    }

    @Override
    public Map<String, Object> criarValoresIniciais() {
        Map<String, Object> filtrosDefault = new HashMap<>();
        return filtrosDefault;
    }

    @Override
    public DadosParaDownload executar() {
        Long idMovimento = getLong("daa10id");
        Aac10 empresa = obterEmpresaAtiva();

        List<TableMap> dados = buscarDadosRelatorio(idMovimento);

        for (dado in dados) {
            Integer mov = dado.getInteger("mov");

            if (mov == 0) {
                dado.put("movimentacao", "0-Entrada");
            } else {
                dado.put("movimentacao", "1-Saída");
            }
        }

        params.put("TITULO", "SCF - Movimento Financeiro");
        params.put("EMPRESA", empresa.getAac10codigo() + "-" + empresa.getAac10na());
        params.put("LOGO_EMPRESA", obterCaminhoImagem("srf", "logoEmpresa.png"));
        params.put("LOGO_REVENDA", obterCaminhoImagem("srf", "logoPrimeDesk.png"));

        return gerarPDF("SCF_Impressao_Movimento", dados);
    }

    // Pasta das imagens do cliente, montada pelo pacote da fórmula (ex.: PrimeDesk.relatorios.scf)
    private String obterCaminhoImagem(String modulo, String arquivo) {
        String cliente = this.getClass().getName().split("\\.")[0];
        return "C:\\SAM-Servidor\\samdev\\resources\\" + cliente + "\\relatorios\\" + modulo + "\\" + arquivo;
    }

    private List<TableMap> buscarDadosRelatorio(Long idMovimento) {
        String sql = "SELECT daa1001mov AS mov, daa1001valor AS valor, daa1001liquido AS liquido, " +
                "aah01codigo AS codtipodoc, aah01nome AS tipodoc, abb01num AS numdoc, abb01parcela AS parcela, " +
                "abe01codigo AS codentidade, abe01nome AS nomeentidade, " +
                "CAST(daa1001json ->> 'descontoq' AS NUMERIC(18,6)) AS desconto, " +
                "CAST(daa1001json ->> 'multaq' AS NUMERIC(18,6)) AS multa, " +
                "CAST(daa1001json ->> 'jurosq' AS NUMERIC(18,6)) AS juros, " +
                "CAST(daa1001json ->> 'encargosq' AS NUMERIC(18,6)) AS encargos, " +
                "daa10nome AS nomemovimento, daa1001dtbaixa AS dtbaixa " +
                "FROM daa10 " +
                "INNER JOIN daa1001 ON daa1001movim = daa10id " +
                "INNER JOIN abb01 ON abb01id = daa1001central " +
                "INNER JOIN aah01 ON aah01id = abb01tipo " +
                "INNER JOIN abe01 ON abe01id = abb01ent " +
                "WHERE daa10id = :idMovimento " +
                "ORDER BY abb01num, abb01parcela";

        return getAcessoAoBanco().buscarListaDeTableMap(sql, Parametro.criar("idMovimento", idMovimento));
    }
}
//meta-sis-eyJkZXNjciI6IlNDRiAtIEltcHJlc3PDo28gTW92aW1lbnRvIEZpbmFuY2Vpcm8iLCJ0aXBvIjoicmVsYXRvcmlvIn0=
