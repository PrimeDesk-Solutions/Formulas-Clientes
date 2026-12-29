package PrimeDesk.relatorios.srf;

import java.awt.Image
import java.awt.Toolkit
import java.awt.image.BufferedImage
import java.time.LocalDate

import br.com.multitec.utils.Utils
import br.com.multitec.utils.collections.TableMap
import com.google.zxing.BarcodeFormat
import com.google.zxing.client.j2se.MatrixToImageWriter
import com.google.zxing.common.BitMatrix
import com.google.zxing.qrcode.QRCodeWriter
import sam.model.entities.aa.Aac10
import sam.model.entities.aa.Aag02
import sam.model.entities.aa.Aag0201
import sam.model.entities.ea.Eaa01
import sam.server.samdev.relatorio.DadosParaDownload
import sam.server.samdev.relatorio.RelatorioBase
import sam.server.samdev.relatorio.TableMapDataSource
import sam.server.samdev.utils.Parametro

class SRF_NFCe extends RelatorioBase {

    @Override
    public String getNomeTarefa() {
        return "SRF - NFCe";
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

        List<TableMap> listItens = new ArrayList<>();
        List<TableMap> listPagamentos = new ArrayList<>();

        for (dado in dados) {
            Long idDoc = dado.getLong("eaa01id");
            List<TableMap> itensDoc = buscarItensDoc(idDoc);
            Integer countItens = 0;
            Image imgQrCode = gerarQrCode(dado.getString("qrCode"));
            Integer tipoInscricao = dado.getInteger("abe01ti");
            String numInscricao = dado.getString("numInscricao");
            String inscricaoFormatada = tipoInscricao == 0 || tipoInscricao == 1 ? formatarInscricao(numInscricao, tipoInscricao) : "";
            List<TableMap> listFormaPagamento = buscarFormaDePagamento(idDoc);

            for (item in itensDoc) {
                countItens++;

                item.put("seq", countItens.toString());
                item.put("key", idDoc);
                listItens.add(item);
            }

            if (listFormaPagamento != null && listFormaPagamento.size() > 0) {
                for (pagamento in listFormaPagamento) {
                    pagamento.put("key", idDoc);
                    pagamento.put("valorPgto", pagamento.getBigDecimal_Zero("valorPgto"));
                    listPagamentos.add(pagamento);
                }
            }

            dado.put("key", idDoc);
            dado.put("imgQrCode", imgQrCode);
            dado.put("numInscricao", inscricaoFormatada);

            if (itensDoc != null) dado.put("qtdTotalItens", itensDoc.size());
        }

        Aac10 empresa = obterEmpresaAtiva();
        if (empresa.getAac10municipio() == null) interromper("Necessário informar o município no cadastro da empresa.");
        Aag0201 aag0201Empresa = getSession().get(Aag0201.class, "aag0201id, aag0201nome, aag0201uf", empresa.getAac10municipio().getAag0201id());
        Aag02 aag02Empresa = getSession().get(Aag02.class, "aag02id, aag02uf", aag0201Empresa.aag0201uf.aag02id);
        String ieEmpresa = getAcessoAoBanco().buscarIEEmpresaPorEstado(empresa.getAac10id(), aag02Empresa.aag02id);

        adicionarParametro("nomeEmpresa", empresa.getAac10rs());
        adicionarParametro("enderecoEmpresa", [empresa.getAac10endereco(), empresa.getAac10numero(), empresa.getAac10bairro()].findAll({ it != null }).join(", "));
        adicionarParametro("ufEmpresa", aag0201Empresa.aag0201nome + " - " + aag02Empresa.aag02uf + (empresa.getAac10cep() != null ? " CEP: " + empresa.getAac10cep() : ""));
        adicionarParametro("inscricaoEmpresa", "CNPJ: " + formatarInscricao(empresa.getAac10ni(), empresa.getAac10ti()) + " IE: " + (ieEmpresa != null ? ieEmpresa : ""));

        // Cria os sub-relatórios
        TableMapDataSource dsPrincipal = new TableMapDataSource(dados);
        dsPrincipal.addSubDataSource("dsItens", listItens, "key", "key");
        dsPrincipal.addSubDataSource("dsPagamentos", listPagamentos, "key", "key");
        adicionarParametro("StreamSub1", carregarArquivoRelatorio("SRF_NFCe_S1"));
        adicionarParametro("StreamSub2", carregarArquivoRelatorio("SRF_NFCe_S2"));

        return gerarPDF("SRF_NFCe", dsPrincipal);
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

        String whereTipos = tipos != null && tipos.size() > 0 ? "AND abb01tipo IN (:tipos) " : "";
        String whereEntidades = entidades != null && entidades.size() > 0 ? "AND abb01ent IN (:entidades) " : "";
        String whereDtEmissao = dtEmissao != null && dtEmissao.size() > 0 ? "AND abb01data BETWEEN :dataIni AND :dataFim " : "";
        String whereDtEntradaSaida = dtEntradaSaida != null && dtEntradaSaida.size() > 0 ? "AND eaa01esdata BETWEEN :dataEntSaidaIni AND :dataEntSaidaFin " : "";
        String whereNumIni = numeroInicial != null ? "AND abb01num >= :numeroInicial " : "";
        String whereNumFim = numeroFinal != null ? "AND abb01num <= :numeroFinal " : "";
        String whereEmpresa = getSamWhere().getWherePadrao("AND", Eaa01.class) + " ";

        String sql = "SELECT DISTINCT eaa0102pvcpf, eaa01id, aah01codigo AS codtipodoc, aah01nome AS nometipodoc, abb01num AS numdoc, eaa01obscontrib, CAST(eaa01json ->> 'vlr_carga_trib' AS NUMERIC(18,6)) AS cargatrib, " +
                "abe01codigo AS codentidade, abe01na AS nomeentidade, abe0101principal.abe0101endereco AS enderecoentidade, abe0101principal.abe0101numero AS numendentidade, eaa01obsfisco, " +
                "abe0101principal.abe0101complem AS complementidade, abe0101principal.abe0101bairro AS bairroentidade, aag0201principal.aag0201nome AS cidadeentidade, aag02principal.aag02uf AS ufentidade, " +
                "abe0101principal.abe0101cep AS cepentidade, abe0101principal.abe0101ddd1 AS dddentidade, abe0101principal.abe0101fone1 AS foneentidade, aab10nome AS usuario, abb01data AS dataemissao, abb01operhora AS horaemissao, " +
                "abe30codigo AS codcondpgto, abe30nome AS descrcondpgto, eaa01totitens AS totalitem, CAST(eaa01json ->> 'desconto' AS NUMERIC(18,6)) AS desconto, eaa01totdoc AS totdoc, " +
                "eaa01nfechave AS chavedoc, eaa01nfeprot AS protocolodoc, eaa01nfedata AS dataautorizacao, eaa01nfehora AS horaautorizacao, abe01ni AS numinscricao, abe01ti, abb01serie AS serie, eaa0102pvqrcodevenda AS qrcode " +
                "FROM eaa01 " +
                "INNER JOIN eaa0101 ON eaa0101doc = eaa01id " +
                "INNER JOIN abb01 ON abb01id = eaa01central " +
                "INNER JOIN aab10 ON aab10id = abb01operuser " +
                "INNER JOIN abe01 ON abe01id = abb01ent " +
                "LEFT JOIN abe0101 AS abe0101principal ON abe0101principal.abe0101ent = abe01id AND abe0101principal.abe0101principal = 1 " +
                "INNER JOIN aah01 ON abb01tipo = aah01id " +
                "LEFT JOIN abe30 ON eaa01cp = abe30id " +
                "LEFT JOIN aag0201 AS aag0201principal ON aag0201principal.aag0201id = abe0101principal.abe0101municipio " +
                "LEFT JOIN aag02 AS aag02principal ON aag0201principal.aag0201uf = aag02principal.aag02id " +
                "INNER JOIN eaa0102 ON eaa0102doc = eaa01id " +
                "WHERE eaa01cancdata IS NULL " +
                whereTipos +
                whereEntidades +
                whereDtEmissao +
                whereNumIni +
                whereNumFim +
                whereDtEntradaSaida +
                whereEmpresa +
                "ORDER BY abb01num";

        Parametro parametroTipo = tipos != null && tipos.size() > 0 ? criarParametroSql("tipos", tipos) : null;
        Parametro parametroEntidade = entidades != null && entidades.size() > 0 ? criarParametroSql("entidades", entidades) : null;
        Parametro parametroDtEmissaoIni = dtEmissao != null && dtEmissao.size() > 0 ? criarParametroSql("dataIni", dtEmissao[0]) : null;
        Parametro parametroDtEmissaoFin = dtEmissao != null && dtEmissao.size() > 0 ? criarParametroSql("dataFim", dtEmissao[1]) : null;
        Parametro parametroDtEntSaiIni = dtEntradaSaida != null && dtEntradaSaida.size() > 0 ? criarParametroSql("dataEntSaidaIni", dtEntradaSaida[0]) : null;
        Parametro parametroDtEntSaiFin = dtEntradaSaida != null && dtEntradaSaida.size() > 0 ? criarParametroSql("dataEntSaidaFin", dtEntradaSaida[1]) : null;
        Parametro parametroNumIni = numeroInicial != null ? criarParametroSql("numeroInicial", numeroInicial) : null;
        Parametro parametroNumFin = numeroFinal != null ? criarParametroSql("numeroFinal", numeroFinal) : null;

        return getAcessoAoBanco().buscarListaDeTableMap(sql, parametroTipo, parametroEntidade, parametroDtEmissaoIni, parametroDtEmissaoFin, parametroNumIni, parametroNumFin, parametroDtEntSaiIni, parametroDtEntSaiFin);
    }

    private List<TableMap> buscarDocumentoById(Long idDoc) {
        String sql = "SELECT DISTINCT eaa0102pvcpf, eaa01id, aah01codigo AS codtipodoc, aah01nome AS nometipodoc, abb01num AS numdoc, eaa01obscontrib, CAST(eaa01json ->> 'vlr_carga_trib' AS NUMERIC(18,6)) AS cargatrib, " +
                "abe01codigo AS codentidade, abe01na AS nomeentidade, abe0101principal.abe0101endereco AS enderecoentidade, abe0101principal.abe0101numero AS numendentidade, eaa01obsfisco, " +
                "abe0101principal.abe0101complem AS complementidade, abe0101principal.abe0101bairro AS bairroentidade, aag0201principal.aag0201nome AS cidadeentidade, aag02principal.aag02uf AS ufentidade, " +
                "abe0101principal.abe0101cep AS cepentidade, abe0101principal.abe0101ddd1 AS dddentidade, abe0101principal.abe0101fone1 AS foneentidade, aab10nome AS usuario, abb01data AS dataemissao, abb01operhora AS horaemissao, " +
                "abe30codigo AS codcondpgto, abe30nome AS descrcondpgto, eaa01totitens AS totalitem, CAST(eaa01json ->> 'desconto' AS NUMERIC(18,6)) AS desconto, eaa01totdoc AS totdoc, " +
                "eaa01nfechave AS chavedoc, eaa01nfeprot AS protocolodoc, eaa01nfedata AS dataautorizacao, eaa01nfehora AS horaautorizacao, abe01ni AS numinscricao, abe01ti, abb01serie AS serie, eaa0102pvqrcodevenda AS qrcode " +
                "FROM eaa01 " +
                "INNER JOIN eaa0101 ON eaa0101doc = eaa01id " +
                "INNER JOIN abb01 ON abb01id = eaa01central " +
                "INNER JOIN aab10 ON aab10id = abb01operuser " +
                "INNER JOIN abe01 ON abe01id = abb01ent " +
                "LEFT JOIN abe0101 AS abe0101principal ON abe0101principal.abe0101ent = abe01id AND abe0101principal.abe0101principal = 1 " +
                "INNER JOIN aah01 ON abb01tipo = aah01id " +
                "LEFT JOIN abe30 ON eaa01cp = abe30id " +
                "LEFT JOIN aag0201 AS aag0201principal ON aag0201principal.aag0201id = abe0101principal.abe0101municipio " +
                "LEFT JOIN aag02 AS aag02principal ON aag0201principal.aag0201uf = aag02principal.aag02id " +
                "INNER JOIN eaa0102 ON eaa0102doc = eaa01id " +
                "WHERE eaa01id = :idDoc " +
                "ORDER BY abb01num";

        return getAcessoAoBanco().buscarListaDeTableMap(sql, Parametro.criar("idDoc", idDoc));
    }

    private List<TableMap> buscarItensDoc(Long id) {
        return getSession().createQuery("SELECT abm01codigo AS coditem, abm01na AS naitem, aam06codigo AS umu, eaa0103qtcoml AS qtditem, eaa0103unit AS unititem, " +
                "eaa0103total AS totitem, eaa0103totdoc AS totdocitem, CAST(eaa0103json ->> 'desconto' AS NUMERIC(18,6)) AS descontoitem " +
                "FROM eaa0103 " +
                "INNER JOIN abm01 ON abm01id = eaa0103item " +
                "LEFT JOIN aam06 ON aam06id = eaa0103umcoml " +
                "WHERE eaa0103doc = :id " +
                "ORDER BY eaa0103seq").setParameters("id", id)
                .getListTableMap();
    }

    private List<TableMap> buscarFormaDePagamento(Long idDoc) {
        String sql = "SELECT abf40descr AS descrformapgto, eaa01131valor AS valorpgto " +
                "FROM eaa01131 " +
                "INNER JOIN eaa0113 ON eaa0113id = eaa01131fin " +
                "INNER JOIN abf40 ON abf40id = eaa01131fp " +
                "WHERE eaa0113doc = :idDoc";

        return getAcessoAoBanco().buscarListaDeTableMap(sql, Parametro.criar("idDoc", idDoc));
    }

    private String formatarInscricao(String ie, Integer tipoInscricao) {
        if (ie == null || ie.isEmpty()) return "";

        // Retira os caracteres que não são números
        ie = ie.replaceAll("\\D", "");

        if (tipoInscricao == 0 && ie.length() != 14) {
            interromper("CNPJ do cliente é inválido");
        } else if (tipoInscricao == 1 && ie.length() != 11) {
            interromper("CPF do cliente é inválido");
        }

        if (tipoInscricao == 0) {
            // Formata CNPJ: 00.000.000/0000-00
            ie = ie.substring(0, 2) + "." +
                    ie.substring(2, 5) + "." +
                    ie.substring(5, 8) + "/" +
                    ie.substring(8, 12) + "-" +
                    ie.substring(12);
        } else {
            // Formata CPF: 000.000.000-00
            ie = ie.substring(0, 3) + "." +
                    ie.substring(3, 6) + "." +
                    ie.substring(6, 9) + "-" +
                    ie.substring(9);
        }

        return ie;
    }

    private Image gerarQrCode(String qrCode) {
        Image imgQrCode = null;
        if (qrCode != null) {
            QRCodeWriter qrCodeWriter = new QRCodeWriter();

            int size = 400;
            BitMatrix bitMatrix = qrCodeWriter.encode(qrCode, BarcodeFormat.QR_CODE, size, size);

            BufferedImage bufferedImage = MatrixToImageWriter.toBufferedImage(bitMatrix);
            imgQrCode = Toolkit.getDefaultToolkit().createImage(bufferedImage.getSource());
        }
        return imgQrCode;
    }
}
//meta-sis-eyJkZXNjciI6IlNSRiAtIEltcHJlc3PDo28gRG9jdW1lbnRvIEludGVybm8iLCJ0aXBvIjoicmVsYXRvcmlvIn0=
//meta-sis-eyJkZXNjciI6IlNSRiAtIE5GQ2UiLCJ0aXBvIjoicmVsYXRvcmlvIn0=
