package Silcon.relatorios.srf;

import java.time.LocalDate

import br.com.multitec.utils.Utils
import br.com.multitec.utils.collections.TableMap
import sam.model.entities.ea.Eaa01
import sam.server.samdev.relatorio.DadosParaDownload
import sam.server.samdev.relatorio.RelatorioBase
import sam.server.samdev.utils.Parametro

class SRF_Impressao_Documento_Coleta extends RelatorioBase {
    // Código da entidade "Consumidor Final" no cadastro do cliente
    private static final String CODIGO_CONSUMIDOR = "9999999100";

    @Override
    public String getNomeTarefa() {
        return "SRF - Impressão Documento Coleta";
    }

    @Override
    public Map<String, Object> criarValoresIniciais() {
        Map<String, Object> filtrosDefault = new HashMap();
        filtrosDefault.put("numeroInicial", "000000001");
        filtrosDefault.put("numeroFinal", "999999999");
        filtrosDefault.put("impressao", "0");

        return Utils.map("filtros", filtrosDefault);
    }

    @Override
    public DadosParaDownload executar() {
        def tipos = getListLong("tipo");
        def numeroInicial = getInteger("numeroInicial");
        def numeroFinal = getInteger("numeroFinal");
        def entidades = getListLong("entidade");
        def dtEmissao = obterPeriodo("dataEmissao");
        def dtEntradaSaida = obterPeriodo("dtEntSai");
        def id = getLong("eaa01id");

        List<TableMap> dados = new ArrayList<>();

        if (id == null) {
            dados = buscarDocumentos(tipos, numeroInicial, numeroFinal, entidades, dtEmissao, dtEntradaSaida);
        } else {
            dados = buscarDocumentoById(id);
        }

        for (dado in dados) {
            Long idDoc = dado.getLong("eaa01id");
            Long idEntidade = dado.getLong("abe01id");
            String codEntidade = dado.getString("codEntidade");
            TableMap tmEnderecoEntrega = buscarEnderecoEntregaDocumento(idDoc);
            TableMap tmEnderecoPrincipal = buscarEnderecoPrincipalEntidade(idEntidade);

            if (tmEnderecoEntrega != null && tmEnderecoEntrega.size() > 0) dado.putAll(tmEnderecoEntrega);
            if (tmEnderecoPrincipal != null && tmEnderecoPrincipal.size() > 0) dado.putAll(tmEnderecoPrincipal);

            if (codEntidade == CODIGO_CONSUMIDOR) { // Consumidor
                if (tmEnderecoEntrega != null && tmEnderecoEntrega.size() > 0) {
                    dado.put("dddEntidade", tmEnderecoEntrega.getString("eaa0101ddd"));
                    dado.put("foneEntidade", tmEnderecoEntrega.getString("eaa0101fone"));
                }
                String comprador = buscarComprador(idDoc);
                dado.put("comprador", comprador);
            } else {
                dado.put("comprador", dado.getString("nomeEntidade"));
            }

            dado.put("key", idDoc);
        }

        adicionarParametro("empresa", obterEmpresaAtiva().getAac10rs());
        adicionarParametro("telefoneEmpresa", montarTelefoneEmpresa());
        adicionarParametro("LOGO_EMPRESA", obterCaminhoImagem("Logo Silcon.png"));
        adicionarParametro("dataIni", dtEmissao == null ? null : dtEmissao[0].format("dd/MM/yyyy"));
        adicionarParametro("dataFim", dtEmissao == null ? null : dtEmissao[1].format("dd/MM/yyyy"));

        return gerarPDF("SRF_Impressao_Documento_Coleta", dados);
    }

    // Pasta das imagens do cliente, montada pelo pacote da fórmula (ex.: Silcon.relatorios.srf)
    private String obterCaminhoImagem(String arquivo) {
        String cliente = this.getClass().getName().split("\\.")[0];
        return "C:\\SAM-Servidor\\samdev\\resources\\" + cliente + "\\relatorios\\srf\\" + arquivo;
    }

    private String montarTelefoneEmpresa() {
        String ddd = obterEmpresaAtiva().getAac10dddFone();
        String fone = obterEmpresaAtiva().getAac10fone();
        if (fone == null) return "";
        return "Telefone: " + (ddd != null ? "(" + ddd + ") " : "") + fone;
    }

    // Período com apenas uma das datas preenchida: completa a outra ponta, para não dar erro nem ignorar o filtro
    private LocalDate[] obterPeriodo(String filtro) {
        LocalDate[] datas = getIntervaloDatas(filtro);
        if (datas == null || (datas[0] == null && datas[1] == null)) return null;
        if (datas[0] == null) datas[0] = LocalDate.of(1900, 1, 1);
        if (datas[1] == null) datas[1] = LocalDate.of(2999, 12, 31);
        return datas;
    }

    private List<TableMap> buscarDocumentos(List<Long> tipos, Integer numeroInicial, Integer numeroFinal, List<Long> entidades, LocalDate[] dtEmissao, LocalDate[] dtEntradaSaida) {

        def whereTipos = tipos != null && tipos.size() > 0 ? "AND abb01tipo IN (:tipos) " : "";
        def whereEntidades = entidades != null && entidades.size() > 0 ? "AND abb01ent IN (:entidades) " : "";
        def whereDtEmissao = dtEmissao != null && dtEmissao.size() > 0 ? "AND abb01data BETWEEN :dataIni AND :dataFim " : "";
        def whereDtEntradaSaida = dtEntradaSaida != null && dtEntradaSaida.size() > 0 ? "AND eaa01esdata BETWEEN :dataEntSaidaIni AND :dataEntSaidaFin " : "";
        def whereNumIni = numeroInicial != null ? "AND abb01num >= :numeroInicial " : "";
        def whereNumFim = numeroFinal != null ? "AND abb01num <= :numeroFinal " : "";
        def whereEmpresa = getSamWhere().getWherePadrao("AND", Eaa01.class) + " ";

        def sql = "SELECT abb01id, eaa01id, aah01codigo AS codtipodoc, aah01nome AS nometipodoc, abb01num AS numdoc, " +
                "ent.abe01codigo AS codentidade, ent.abe01nome AS nomeentidade, " +
                "aab10nome AS usuariologado, abb01data AS dtvenda, " +
                "abe30codigo AS codcondpgto, abe30nome AS descrcondpgto, eaa01totitens AS totalitem, CAST(eaa01json ->> 'desconto' AS NUMERIC(18,6)) AS desconto, eaa01totdoc AS totdoc, " +
                "eaa01obsusoint AS obsinterno, CAST(eaa01json ->> 'com_nota' AS INTEGER) AS comnota, ent.abe01id AS abe01id, rep0.abe01na AS usuario " +
                "FROM eaa01 " +
                "INNER JOIN abb01 ON abb01id = eaa01central " +
                "INNER JOIN aab10 ON aab10id = abb01operuser " +
                "INNER JOIN abe01 AS ent ON ent.abe01id = abb01ent " +
                "INNER JOIN aah01 ON abb01tipo = aah01id " +
                "LEFT JOIN abe30 ON eaa01cp = abe30id " +
                "LEFT JOIN abe01 AS rep0 ON rep0.abe01id = eaa01rep0 " +
                "WHERE eaa01cancdata IS NULL " +
                whereTipos +
                whereEntidades +
                whereDtEmissao +
                whereNumIni +
                whereNumFim +
                whereDtEntradaSaida +
                whereEmpresa +
                "ORDER BY abb01num";

        def parametroTipo = tipos != null && tipos.size() > 0 ? criarParametroSql("tipos", tipos) : null;
        def parametroEntidade = entidades != null && entidades.size() > 0 ? criarParametroSql("entidades", entidades) : null;
        def parametroDtEmissaoIni = dtEmissao != null && dtEmissao.size() > 0 ? criarParametroSql("dataIni", dtEmissao[0]) : null;
        def parametroDtEmissaoFin = dtEmissao != null && dtEmissao.size() > 0 ? criarParametroSql("dataFim", dtEmissao[1]) : null;
        def parametroDtEntSaiIni = dtEntradaSaida != null && dtEntradaSaida.size() > 0 ? criarParametroSql("dataEntSaidaIni", dtEntradaSaida[0]) : null;
        def parametroDtEntSaiFin = dtEntradaSaida != null && dtEntradaSaida.size() > 0 ? criarParametroSql("dataEntSaidaFin", dtEntradaSaida[1]) : null;
        def parametroNumIni = numeroInicial != null ? criarParametroSql("numeroInicial", numeroInicial) : null;
        def parametroNumFin = numeroFinal != null ? criarParametroSql("numeroFinal", numeroFinal) : null;

        return getAcessoAoBanco().buscarListaDeTableMap(sql, parametroTipo, parametroEntidade, parametroDtEmissaoIni, parametroDtEmissaoFin, parametroNumIni, parametroNumFin, parametroDtEntSaiIni, parametroDtEntSaiFin);
    }

    private List<TableMap> buscarDocumentoById(Long idDoc) {
        def sql = "SELECT abb01id, eaa01id, aah01codigo AS codtipodoc, aah01nome AS nometipodoc, abb01num AS numdoc, " +
                "ent.abe01codigo AS codentidade, ent.abe01nome AS nomeentidade, " +
                "aab10nome AS usuariologado, abb01data AS dtvenda, " +
                "abe30codigo AS codcondpgto, abe30nome AS descrcondpgto, eaa01totitens AS totalitem, CAST(eaa01json ->> 'desconto' AS NUMERIC(18,6)) AS desconto, eaa01totdoc AS totdoc, " +
                "eaa01obsusoint AS obsinterno, CAST(eaa01json ->> 'com_nota' AS INTEGER) AS comnota, ent.abe01id AS abe01id, rep0.abe01na AS usuario " +
                "FROM eaa01 " +
                "INNER JOIN abb01 ON abb01id = eaa01central " +
                "INNER JOIN aab10 ON aab10id = abb01operuser " +
                "INNER JOIN abe01 AS ent ON ent.abe01id = abb01ent " +
                "INNER JOIN aah01 ON abb01tipo = aah01id " +
                "LEFT JOIN abe30 ON eaa01cp = abe30id " +
                "LEFT JOIN abe01 AS rep0 ON rep0.abe01id = eaa01rep0 " +
                "WHERE eaa01id = :idDoc " +
                "ORDER BY abb01num";

        return getAcessoAoBanco().buscarListaDeTableMap(sql, Parametro.criar("idDoc", idDoc));
    }

    private TableMap buscarEnderecoPrincipalEntidade(Long idEntidade) {
        return getSession().createQuery(
                "SELECT abe0101endereco AS enderecoentidade, abe0101numero AS numendentidade, " +
                        "abe0101complem AS complementidade, abe0101bairro AS bairroentidade, " +
                        "abe0101cep AS cepentidade, " +
                        "abe0101ddd1 AS dddentidade, abe0101fone1 AS foneentidade, aag0201nome AS cidadeentidade, aag02uf AS ufentidade " +
                        "FROM abe0101 " +
                        "LEFT JOIN aag0201 ON aag0201id = abe0101municipio " +
                        "LEFT JOIN aag02 ON aag0201uf = aag02id " +
                        "WHERE abe0101ent = :idEntidade " +
                        "AND abe0101principal = 1")
                .setParameter("idEntidade", idEntidade)
                .setMaxResult(1).getUniqueTableMap();
    }

    private TableMap buscarEnderecoEntregaDocumento(Long idDoc) {
        return getSession().createQuery(
                "SELECT eaa0101local AS localentrega, eaa0101bairro AS bairroentregaent, eaa0101endereco AS enderecoentregaent, " +
                        "eaa0101numero AS numeroentregaent, eaa0101cep AS cepentregaent, eaa0101complem AS complementregaent, " +
                        "aag0201nome AS cidadeentregaent, aag02uf AS ufentregaentidade, eaa0101ddd, eaa0101fone " +
                        "FROM eaa0101 " +
                        "LEFT JOIN aag0201 ON aag0201id = eaa0101municipio " +
                        "LEFT JOIN aag02 ON aag0201uf = aag02id " +
                        "WHERE eaa0101doc = :idDoc " +
                        "AND eaa0101entrega = 1")
                .setParameter("idDoc", idDoc)
                .setMaxResult(1).getUniqueTableMap();
    }

    private String buscarComprador(Long idDoc) {
        String sql = "SELECT DISTINCT eaa0102pvcomprador FROM eaa0102 WHERE eaa0102doc = :idDoc";
        return getAcessoAoBanco().obterString(sql, Parametro.criar("idDoc", idDoc));
    }
}
//meta-sis-eyJkZXNjciI6IlNSRiAtIEltcHJlc3PDo28gRG9jdW1lbnRvIENvbGV0YSIsInRpcG8iOiJyZWxhdG9yaW8ifQ==