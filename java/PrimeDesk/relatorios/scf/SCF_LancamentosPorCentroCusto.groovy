package PrimeDesk.relatorios.scf;

import java.time.LocalDate;

import br.com.multitec.utils.Utils;
import br.com.multitec.utils.collections.TableMap;
import sam.model.entities.aa.Aac10;
import sam.model.entities.da.Dab10;
import sam.server.samdev.relatorio.DadosParaDownload;
import sam.server.samdev.relatorio.RelatorioBase;
import sam.server.samdev.utils.Parametro;

public class SCF_LancamentosPorCentroCusto extends RelatorioBase {
    @Override
    public String getNomeTarefa() {
        return "SCF - Lançamentos por Centro de Custo";
    }

    @Override
    public Map<String, Object> criarValoresIniciais() {
        Map<String, Object> filtrosDefault = new HashMap<>();
        filtrosDefault.put("exportar", "0");
        filtrosDefault.put("classe", "0");
        return Utils.map("filtros", filtrosDefault);
    }

    @Override
    public DadosParaDownload executar() {
        List<Long> idsDeptos = getListLong("departamento");
        LocalDate[] datas = obterPeriodo("data");
        List<Long> contasCorrentes = getListLong("contaCorrente");
        Integer movimentacao = getInteger("classe");
        Integer impressao = getInteger("exportar");
        Aac10 empresa = obterEmpresaAtiva();

        List<TableMap> dados = buscarDadosRelatorio(idsDeptos, datas, contasCorrentes, movimentacao, empresa);

        params.put("TITULO", "SCF - Lançamentos por Centro de Custos");
        params.put("EMPRESA", empresa.getAac10codigo() + " - " + empresa.getAac10na());

        if (impressao == 1) return gerarXLSX("SCF_Lancamentos_Por_Centro_Custo_Excel", dados);

        return gerarPDF("SCF_Lancamentos_Por_Centro_Custo_PDF", dados);
    }

    // Período com apenas uma das datas preenchida: completa a outra ponta, para não dar erro nem ignorar o filtro
    private LocalDate[] obterPeriodo(String filtro) {
        LocalDate[] datas = getIntervaloDatas(filtro);
        if (datas == null || (datas[0] == null && datas[1] == null)) return null;
        if (datas[0] == null) datas[0] = LocalDate.of(1900, 1, 1);
        if (datas[1] == null) datas[1] = LocalDate.of(2999, 12, 31);
        return datas;
    }

    private List<TableMap> buscarDadosRelatorio(List<Long> idsDeptos, LocalDate[] datas, List<Long> contasCorrentes, Integer movimentacao, Aac10 empresa) {
        LocalDate dtInicial = null;
        LocalDate dtFinal = null;
        if (datas != null) {
            dtInicial = datas[0];
            dtFinal = datas[1];
        }

        String whereEmpresa = getSamWhere().getWherePadrao("WHERE", Dab10.class) + " ";
        String whereDepartamento = idsDeptos != null && idsDeptos.size() > 0 ? "AND abb11id IN (:idsDeptos) " : "";
        String whereDatas = dtInicial != null && dtFinal != null ? "AND dab10data BETWEEN :dtInicial AND :dtFinal " : "";
        String whereContasCorrentes = contasCorrentes != null && contasCorrentes.size() > 0 ? "AND EXISTS (SELECT 1 FROM dab1002 WHERE dab1002lct = dab10id AND dab1002cc IN (:contasCorrentes)) " : "";
        String whereMovimentacao = movimentacao == 0 ? "AND dab10mov IN (0,1) " : movimentacao == 1 ? "AND dab10mov = 1 " : "AND dab10mov = 0 ";

        Parametro parametroDepartamento = idsDeptos != null && idsDeptos.size() > 0 ? Parametro.criar("idsDeptos", idsDeptos) : null;
        Parametro parametroDtInicial = dtInicial != null && dtFinal != null ? Parametro.criar("dtInicial", dtInicial) : null;
        Parametro parametroDtFinal = dtInicial != null && dtFinal != null ? Parametro.criar("dtFinal", dtFinal) : null;
        Parametro parametroContasCorrentes = contasCorrentes != null && contasCorrentes.size() > 0 ? Parametro.criar("contasCorrentes", contasCorrentes) : null;

        String sql = "SELECT abb11codigo AS coddepto, abb11nome AS nomedepto, dab10data AS dtlcto, " +
                "contas.codcc, contas.nomecc, dab10historico AS historico, " +
                "CASE WHEN dab10mov = 0 THEN 'C' ELSE 'D' END AS movimentacao, dab1001valor AS valor " +
                "FROM dab10 " +
                "INNER JOIN dab1001 ON dab1001lct = dab10id " +
                "INNER JOIN abb11 ON abb11id = dab1001depto " +
                // Contas em subconsulta (e não JOIN), para o valor não repetir quando o lançamento usa mais de uma conta
                "LEFT JOIN LATERAL (SELECT STRING_AGG(dab01codigo, ', ' ORDER BY dab01codigo) AS codcc, STRING_AGG(dab01nome, ', ' ORDER BY dab01codigo) AS nomecc " +
                "FROM dab1002 INNER JOIN dab01 ON dab01id = dab1002cc " +
                "WHERE dab1002lct = dab10id) AS contas ON TRUE " +
                whereEmpresa +
                whereDepartamento +
                whereDatas +
                whereContasCorrentes +
                whereMovimentacao +
                "ORDER BY abb11codigo, dab10data, dab10id";

        return getAcessoAoBanco().buscarListaDeTableMap(sql, parametroDepartamento, parametroDtInicial, parametroDtFinal, parametroContasCorrentes);
    }
}
//meta-sis-eyJkZXNjciI6IlNDRiAtIExhbsOnYW1lbnRvcyBwb3IgQ2VudHJvIGRlIEN1c3RvIiwidGlwbyI6InJlbGF0b3JpbyJ9
//meta-sis-eyJkZXNjciI6IlNDRiAtIExhbsOnYW1lbnRvcyBwb3IgQ2VudHJvIGRlIEN1c3RvIiwidGlwbyI6InJlbGF0b3JpbyJ9
//meta-sis-eyJkZXNjciI6IlNDRiAtIExhbsOnYW1lbnRvcyBwb3IgQ2VudHJvIGRlIEN1c3RvIiwidGlwbyI6InJlbGF0b3JpbyJ9
