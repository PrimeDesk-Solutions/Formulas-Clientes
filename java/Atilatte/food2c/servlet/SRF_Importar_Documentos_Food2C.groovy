package Atilatte.food2c.servlet

import br.com.multiorm.ColumnType
import br.com.multiorm.criteria.join.Joins
import br.com.multitec.utils.StringUtils
import br.com.multitec.utils.ValidacaoException;
import sam.dto.samdev.DashboardMetadata
import sam.dto.samdev.DashboardMetadata.TipoDashboard
import sam.dto.srf.FormulaSRFCalculoDocumentoDto
import sam.model.entities.aa.Aac01
import sam.model.entities.aa.Aag0201
import sam.model.entities.ab.Aba60
import sam.model.entities.ab.Aba6001
import sam.model.entities.ab.Abe01
import sam.model.entities.aa.Aag01
import sam.model.entities.ab.Abe0101
import sam.model.entities.ab.Abe10
import sam.model.entities.ab.Abe1001
import sam.model.entities.ab.Abm01
import sam.model.entities.ab.Abb01
import sam.server.samdev.relatorio.ServletBase
import org.springframework.http.ResponseEntity
import org.springframework.http.MediaType
import sam.server.srf.service.SRFService
import java.util.stream.Collectors
import br.com.multitec.utils.jackson.JSonMapperCreator
import java.math.RoundingMode
import java.text.Normalizer
import java.time.LocalDateTime
import java.time.OffsetDateTime
import br.com.multitec.utils.Utils
import br.com.multitec.utils.collections.TableMap
import br.com.multitec.utils.xml.ElementXml
import br.com.multitec.utils.xml.XMLConverter
import sam.dicdados.FormulaTipo
import sam.model.entities.aa.Aam06
import sam.model.entities.ea.Eaa01
import sam.model.entities.ea.Eaa0103
import sam.server.samdev.formula.FormulaBase
import sam.server.samdev.utils.Parametro
import sam.model.entities.aa.Aaj10;
import com.fasterxml.jackson.core.type.TypeReference
import sam.model.entities.aa.Aaj15;
import br.com.multiorm.criteria.criterion.Criterions

public class SRF_Importar_Documentos_Food2C extends ServletBase {

    @Override
    public String getNome() throws Exception {
        return null;
    }

    @Override
    public DashboardMetadata getMetadata() throws Exception {
        return null;
    }

    private Map<String, String> alinhamento;
    private Eaa01 eaa01;
    private static final String CODIGO_ENTIDADE_B2B = "0105613001"; // Entidade dona do cadastro B2B (abe10) com os códigos de item do fornecedor

    private ElementXml elementXmlNfe;
    private String xmlOriginal;


    // Sempre responde HTTP 200 com { sucesso, mensagem, numDoc }.
    // Se der erro, desfaz a transação (nada fica gravado pela metade, nem a entidade cadastrada)
    // e devolve a mensagem do erro, para o SRF1002 mostrar na coluna "Mensagem" do spread.
    @Override
    public ResponseEntity<Object> executar() {
        TableMap retorno = new TableMap();
        String numDoc = null;

        try {
            //verificando se a transação está aberta
            if (!getSession().transactionOpened) {
                getSession().beginTransaction();
            }

            String req = httpServletRequest.getReader().lines().collect(Collectors.joining());
            TableMap body = JSonMapperCreator.create().read(req, new TypeReference<TableMap>() {});
            numDoc = body.getString("numero");

            Long abd01id = body.getLong("abd01id");
            if (abd01id == null) throw new ValidacaoException("PCD não informado para importar o documento " + numDoc + ".");

            importarDocumento(body.getString("xml"), numDoc, abd01id);

            getSession().commit();

            retorno.put("sucesso", true);
            retorno.put("mensagem_importacao", "Documento importado com sucesso.");
        } catch (Exception e) {
            try {
                if (getSession().transactionOpened) getSession().rollback();
            } catch (Exception ignorado) {
                // falha no rollback não pode esconder o erro original
            }

            retorno.put("sucesso", false);
            retorno.put("mensagem_importacao", descreverErro(e));
        }

        retorno.put("numDoc", numDoc);

        return ResponseEntity.ok()
                .contentType(MediaType.APPLICATION_JSON)
                .body(retorno);
    }

    // Exceções como NullPointerException chegam com getMessage() == null:
    // procura uma mensagem nas causas; se não houver, informa o tipo e a linha do erro.
    private String descreverErro(Throwable e) {
        Throwable atual = e;
        while (atual != null) {
            String msg = atual.getMessage();
            if (msg != null && !msg.trim().isEmpty()) return msg;
            if (atual.getCause() == null || atual.getCause() == atual) break;
            atual = atual.getCause();
        }
        StackTraceElement origem = (atual.getStackTrace().length > 0) ? atual.getStackTrace()[0] : null;
        return "Erro inesperado (" + atual.getClass().getSimpleName() + (origem != null ? " em " + origem.toString() : "") + ")";
    }

    private void importarDocumento(String xml, String numDoc, Long abd01id) {
        carregarXml(xml);

        boolean isGravado = verificarDocumentoSalvo();
        if(isGravado)
            throw new ValidacaoException("Documento já existente no sistema.")

        SRFService srfService = instanciarService(SRFService.class);

        selecionarAlinhamento("02");

        if(!elementXmlNfe.getNodeName().equals("nfeProc")) throw new ValidacaoException("Não foi encontrada a tag nfeProc no XML do documento " + numDoc);

        // O XML pode vir com a raiz <NFe> (só a nota) ou <nfeProc> (nota + protocolo de autorização)
        ElementXml elementNFe = "NFe".equals(elementXmlNfe.getNodeName())
                ? elementXmlNfe
                : elementXmlNfe.getChildNode("NFe");

        if(elementNFe == null) throw new ValidacaoException("Não encontrado tag NFe no XML do documento " + numDoc);

        ElementXml elementInfNFe = elementNFe.getChildNode("infNFe");
        if(elementInfNFe == null) throw new ValidacaoException("Não encontrado tag infNFe no XML do documento " + numDoc);;

        ElementXml elementDest = elementInfNFe.getChildNode("dest")

        Abe01 abe01 = buscarEntidade(elementDest);

        eaa01 = srfService.comporDocumentoPadrao(abe01.abe01id, abd01id, null);   // PCD escolhido na tela da Food2C

        ElementXml elementIde = elementInfNFe.getChildNode("ide");
        Abb01 abb01 = eaa01.eaa01central;
        abb01.abb01serie = elementIde.getChildValue("serie");
        abb01.abb01num = Integer.parseInt(elementIde.getChildValue("nNF"));

        // Campos Documentos
        //eaa01.eaa01totItens =
        TableMap eaa01json = eaa01.getEaa01json();

        //Percorrendo os itens do XML
        List<ElementXml> det = elementInfNFe.getChildNodes("det");
        if(det != null && det.size() > 0) {
            // O cProd do XML é o código do fornecedor: o item do SAM é obtido pelo cadastro B2B (abe10/abe1001)
            Abe10 abe10 = buscarCadastroB2B(numDoc);

            for(ElementXml elementnItem : det) {
                Integer nItem = Integer.parseInt(elementnItem.getAttValue("nItem"));
                ElementXml elementProd = elementnItem.getChildNode("prod");
                if(elementProd == null) throw new ValidacaoException("Tag prod não encontrada no item " + nItem + " do documento " + numDoc);
                String cProd = elementProd.getChildValue("cProd");
                Abm01 abm01 = buscarItemPeloCodigoB2B(abe10, cProd, nItem, numDoc);
                Eaa0103 eaa0103 = srfService.comporItemDoDocumentoPadrao(eaa01, abm01.abm01id);

                // Prenche os campos fixo dos itens
                eaa0103.eaa0103seq = Integer.parseInt(elementnItem.getAttValue("nItem"))
                eaa0103.eaa0103qtComl = new BigDecimal(elementProd.getChildValue("qCom"));
                eaa0103.eaa0103unit = new BigDecimal(elementProd.getChildValue("vUnCom"));
                eaa0103.eaa0103total = new BigDecimal(elementProd.getChildValue("vProd"));

                TableMap eaa0103json = eaa0103.getEaa0103json();

                ElementXml elementprod = elementnItem.getChildNode("prod");

                def uTrib = elementprod.getChildValue("uTrib");
                def uCom = elementprod.getChildValue("uCom");

                Aam06 aam06trib = getAcessoAoBanco().buscarRegistroUnico("SELECT aam06id, aam06codigo FROM Aam06 WHERE aam06codigo = :uTrib", Parametro.criar("uTrib", uTrib));
                if(aam06trib != null) eaa0103.setEaa0103umt(aam06trib);

                // Unidade de Medida de Venda
                eaa0103.eaa0103json.put("umv", uCom);

                // CFOP
                def cfop = elementprod.getChildValue("CFOP");

                Aaj15 aaj15 = getAcessoAoBanco().buscarRegistroUnico("SELECT * FROM aaj15 WHERE aaj15codigo = :cfop", Parametro.criar("cfop", cfop));

                eaa0103.eaa0103cfop = aaj15;

                setarValorJson(eaa0103json, getCampo("113-I14","qTrib"), obterValorXml(elementprod, "qTrib", 4));

                setarValorJson(eaa0103json, getCampo("113a-I14a","vUnTrib"), obterValorXml(elementprod, "vUnTrib", 2));

                setarValorJson(eaa0103json, getCampo("114-I15","vFrete"), obterValorXml(elementprod, "vFrete", 2));

                setarValorJson(eaa0103json, getCampo("115-I16","vSeg"), obterValorXml(elementprod, "vSeg", 2));

                setarValorJson(eaa0103json, getCampo("116-I17","vDesc"), obterValorXml(elementprod, "vDesc", 2));

                setarValorJson(eaa0103json, getCampo("116a-I17a","vOutro"), obterValorXml(elementprod, "vOutro", 2));


                //M. Tributos incidentes no Produto ou Serviço
                ElementXml elementimposto = elementnItem.getChildNode("imposto");

                setarValorJson(eaa0103json, getCampo("163a-M02","vTotTrib"), obterValorXml(elementimposto, "vTotTrib", 2));

                //N. ICMS Normal e ST
                ElementXml elementICMS = elementimposto.getChildNode("ICMS");

                //Grupo Tributação do ICMS = 00
                ElementXml elementICMS00 = elementICMS.getChildNode("ICMS00");

                if(elementICMS00 != null) {
                    eaa0103.eaa0103cstIcms = getSession().get(Aaj10.class, Criterions.eq("aaj10codigo", "000" ))
                    setarValorJson(eaa0103json, getCampo("169-N15","vBC"), obterValorXml(elementICMS00, "vBC", 2));
                    setarValorJson(eaa0103json, getCampo("170-N16","pICMS"), obterValorXml(elementICMS00, "pICMS", 2));
                    setarValorJson(eaa0103json, getCampo("171-N17","vICMS"), obterValorXml(elementICMS00, "vICMS", 2));

                    // FCP
                    setarValorJson(eaa0103json, getCampo("184.2-N23b","pFCPST"), obterValorXml(elementICMS00, "pFCPST", 2));
                    setarValorJson(eaa0103json, getCampo("184.4-N23d","vFCPST"), obterValorXml(elementICMS00, "vFCPST", 2));
                }

                //Grupo Tributação do ICMS = 10
                ElementXml elementICMS10 = elementICMS.getChildNode("ICMS10");
                if(elementICMS10 != null) {
                    eaa0103.eaa0103cstIcms = getSession().get(Aaj10.class, Criterions.eq("aaj10codigo", "010" ))
                    setarValorJson(eaa0103json, getCampo("176-N15","vBC"), obterValorXml(elementICMS10, "vBC", 2));
                    setarValorJson(eaa0103json, getCampo("177-N16","pICMS"), obterValorXml(elementICMS10, "pICMS", 2));
                    setarValorJson(eaa0103json, getCampo("178-N17","vICMS"), obterValorXml(elementICMS10, "vICMS", 2));
                    setarValorJson(eaa0103json, getCampo("180-N19","pMVAST"), obterValorXml(elementICMS10, "pMVAST", 2));
                    setarValorJson(eaa0103json, getCampo("181-N20","pRedBCST"), obterValorXml(elementICMS10, "pRedBCST", 2));
                    setarValorJson(eaa0103json, getCampo("182-N21","vBCST"), obterValorXml(elementICMS10, "vBCST", 2));
                    setarValorJson(eaa0103json, getCampo("183-N22","pICMSST"), obterValorXml(elementICMS10, "pICMSST", 2));
                    setarValorJson(eaa0103json, getCampo("184-N23","vICMSST"), obterValorXml(elementICMS10, "vICMSST", 2));

                    // FCP
                    setarValorJson(eaa0103json, getCampo("184.1-N23a","vBCFCPST"), obterValorXml(elementICMS10, "vBCFCPST", 2));
                    setarValorJson(eaa0103json, getCampo("184.2-N23b","pFCPST"), obterValorXml(elementICMS10, "pFCPST", 2));
                    setarValorJson(eaa0103json, getCampo("184.4-N23d","vFCPST"), obterValorXml(elementICMS10, "vFCPST", 2));

                }

                //Grupo Tributação do ICMS = 20
                ElementXml elementICMS20 = elementICMS.getChildNode("ICMS20");
                if(elementICMS20 != null) {
                    eaa0103.eaa0103cstIcms = getSession().get(Aaj10.class, Criterions.eq("aaj10codigo", "020" ))
                    setarValorJson(eaa0103json, getCampo("189-N14","pRedBC"), obterValorXml(elementICMS20, "pRedBC", 2));
                    setarValorJson(eaa0103json, getCampo("190-N15","vBC"), obterValorXml(elementICMS20, "vBC", 2));
                    setarValorJson(eaa0103json, getCampo("191-N16","pICMS"), obterValorXml(elementICMS20, "pICMS", 2));
                    setarValorJson(eaa0103json, getCampo("192-N17","vICMS"), obterValorXml(elementICMS20, "vICMS", 2));

                    // FCP
                    setarValorJson(eaa0103json, getCampo("184.1-N23a","vBCFCPST"), obterValorXml(elementICMS20, "vBCFCPST", 2));
                    setarValorJson(eaa0103json, getCampo("184.2-N23b","pFCPST"), obterValorXml(elementICMS20, "pFCPST", 2));
                    setarValorJson(eaa0103json, getCampo("184.4-N23d","vFCPST"), obterValorXml(elementICMS20, "vFCPST", 2));
                }

                //Grupo Tributação do ICMS = 30
                ElementXml elementICMS30 = elementICMS.getChildNode("ICMS30");
                if(elementICMS30 != null) {
                    eaa0103.eaa0103cstIcms = getSession().get(Aaj10.class, Criterions.eq("aaj10codigo", "030" ))
                    setarValorJson(eaa0103json, getCampo("197-N19","pMVAST"), obterValorXml(elementICMS30, "pMVAST", 2));
                    setarValorJson(eaa0103json, getCampo("198-N20","pRedBCST"), obterValorXml(elementICMS30, "pRedBCST", 2));
                    setarValorJson(eaa0103json, getCampo("199-N21","vBCST"), obterValorXml(elementICMS30, "vBCST", 2));
                    setarValorJson(eaa0103json, getCampo("200-N22","pICMSST"), obterValorXml(elementICMS30, "pICMSST", 2));
                    setarValorJson(eaa0103json, getCampo("201-N23","vICMSST"), obterValorXml(elementICMS30, "vICMSST", 2));

                    // FCP
                    setarValorJson(eaa0103json, getCampo("184.1-N23a","vBCFCPST"), obterValorXml(elementICMS30, "vBCFCPST", 2));
                    setarValorJson(eaa0103json, getCampo("184.2-N23b","pFCPST"), obterValorXml(elementICMS30, "pFCPST", 2));
                    setarValorJson(eaa0103json, getCampo("184.4-N23d","vFCPST"), obterValorXml(elementICMS30, "vFCPST", 2));
                }

                //Grupo Tributação do ICMS = 40
                ElementXml elementICMS40 = elementICMS.getChildNode("ICMS40");
                if(elementICMS40 != null) {
                    eaa0103.eaa0103cstIcms = getSession().get(Aaj10.class, Criterions.eq("aaj10codigo", "040" ))
                    setarValorJson(eaa0103json, getCampo("204.01-N17","vICMS"), obterValorXml(elementICMS40, "vICMS", 2));
                }

                //Grupo Tributação do ICMS = 51
                ElementXml elementICMS51 = elementICMS.getChildNode("ICMS51");
                if(elementICMS51 != null) {
                    eaa0103.eaa0103cstIcms = getSession().get(Aaj10.class, Criterions.eq("aaj10codigo", "051" ))
                    setarValorJson(eaa0103json, getCampo("209-N14","pRedBC"), obterValorXml(elementICMS51, "pRedBC", 2));
                    setarValorJson(eaa0103json, getCampo("210-N15","vBC"), obterValorXml(elementICMS51, "vBC", 2));
                    setarValorJson(eaa0103json, getCampo("211-N16","pICMS"), obterValorXml(elementICMS51, "pICMS", 2));
                    setarValorJson(eaa0103json, getCampo("212-N17","vICMS"), obterValorXml(elementICMS51, "vICMS", 2));

                    // FCP
                    setarValorJson(eaa0103json, getCampo("184.1-N23a","vBCFCPST"), obterValorXml(elementICMS51, "vBCFCPST", 2));
                    setarValorJson(eaa0103json, getCampo("184.2-N23b","pFCPST"), obterValorXml(elementICMS51, "pFCPST", 2));
                    setarValorJson(eaa0103json, getCampo("184.4-N23d","vFCPST"), obterValorXml(elementICMS51, "vFCPST", 2));
                }

                //Grupo Tributação do ICMS = 60
                ElementXml elementICMS60 = elementICMS.getChildNode("ICMS60");
                if(elementICMS60 != null) {
                    eaa0103.eaa0103cstIcms = getSession().get(Aaj10.class, Criterions.eq("aaj10codigo", "060" ))
                    setarValorJson(eaa0103json, getCampo("216-N26","vBCSTRet"), obterValorXml(elementICMS60, "vBCSTRet", 2));
                    setarValorJson(eaa0103json, getCampo("217-N27","vICMSSTRet"), obterValorXml(elementICMS60, "vICMSSTRet", 2));

                    // FCP
                    setarValorJson(eaa0103json, getCampo("184.1-N23a","vBCFCPST"), obterValorXml(elementICMS60, "vBCFCPST", 2));
                    setarValorJson(eaa0103json, getCampo("184.2-N23b","pFCPST"), obterValorXml(elementICMS60, "pFCPST", 2));
                    setarValorJson(eaa0103json, getCampo("184.4-N23d","vFCPST"), obterValorXml(elementICMS60, "vFCPST", 2));
                }

                //Grupo Tributação do ICMS = 70
                ElementXml elementICMS70 = elementICMS.getChildNode("ICMS70");
                if(elementICMS70 != null) {
                    eaa0103.eaa0103cstIcms = getSession().get(Aaj10.class, Criterions.eq("aaj10codigo", "070" ))
                    setarValorJson(eaa0103json, getCampo("222-N14","pRedBC"), obterValorXml(elementICMS70, "pRedBC", 2));
                    setarValorJson(eaa0103json, getCampo("223-N15","vBC"), obterValorXml(elementICMS70, "vBC", 2));
                    setarValorJson(eaa0103json, getCampo("224-N16","pICMS"), obterValorXml(elementICMS70, "pICMS", 2));
                    setarValorJson(eaa0103json, getCampo("225-N17","vICMS"), obterValorXml(elementICMS70, "vICMS", 2));
                    setarValorJson(eaa0103json, getCampo("227-N19","pMVAST"), obterValorXml(elementICMS70, "pMVAST", 2));
                    setarValorJson(eaa0103json, getCampo("228-N20","pRedBCST"), obterValorXml(elementICMS70, "pRedBCST", 2));
                    setarValorJson(eaa0103json, getCampo("229-N21","vBCST"), obterValorXml(elementICMS70, "vBCST", 2));
                    setarValorJson(eaa0103json, getCampo("230-N22","pICMSST"), obterValorXml(elementICMS70, "pICMSST", 2));
                    setarValorJson(eaa0103json, getCampo("231-N23","vICMSST"), obterValorXml(elementICMS70, "vICMSST", 2));

                    // FCP
                    setarValorJson(eaa0103json, getCampo("184.1-N23a","vBCFCPST"), obterValorXml(elementICMS70, "vBCFCPST", 2));
                    setarValorJson(eaa0103json, getCampo("184.2-N23b","pFCPST"), obterValorXml(elementICMS70, "pFCPST", 2));
                    setarValorJson(eaa0103json, getCampo("184.4-N23d","vFCPST"), obterValorXml(elementICMS70, "vFCPST", 2));
                }

                //Grupo Tributação do ICMS = 90
                ElementXml elementICMS90 = elementICMS.getChildNode("ICMS90");
                if(elementICMS90 != null) {
                    eaa0103.eaa0103cstIcms = getSession().get(Aaj10.class, Criterions.eq("aaj10codigo", "090" ))
                    setarValorJson(eaa0103json, getCampo("236-N15","vBC"), obterValorXml(elementICMS90, "vBC", 2));
                    setarValorJson(eaa0103json, getCampo("237-N14","pRedBC"), obterValorXml(elementICMS90, "pRedBC", 2));
                    setarValorJson(eaa0103json, getCampo("238-N16","pICMS"), obterValorXml(elementICMS90, "pICMS", 2));
                    setarValorJson(eaa0103json, getCampo("239-N17","vICMS"), obterValorXml(elementICMS90, "vICMS", 2));
                    setarValorJson(eaa0103json, getCampo("241-N19","pMVAST"), obterValorXml(elementICMS90, "pMVAST", 2));
                    setarValorJson(eaa0103json, getCampo("242-N20","pRedBCST"), obterValorXml(elementICMS90, "pRedBCST", 2));
                    setarValorJson(eaa0103json, getCampo("243-N21","vBCST"), obterValorXml(elementICMS90, "vBCST", 2));
                    setarValorJson(eaa0103json, getCampo("244-N22","pICMSST"), obterValorXml(elementICMS90, "pICMSST", 2));
                    setarValorJson(eaa0103json, getCampo("245-N23","vICMSST"), obterValorXml(elementICMS90, "vICMSST", 2));

                    // FCP
                    setarValorJson(eaa0103json, getCampo("184.1-N23a","vBCFCPST"), obterValorXml(elementICMS90, "vBCFCPST", 2));
                    setarValorJson(eaa0103json, getCampo("184.2-N23b","pFCPST"), obterValorXml(elementICMS90, "pFCPST", 2));
                    setarValorJson(eaa0103json, getCampo("184.4-N23d","vFCPST"), obterValorXml(elementICMS90, "vFCPST", 2));
                }

                //Grupo Tributação do ICMS Part
                ElementXml elementICMSPart = elementICMS.getChildNode("ICMSPart");
                if(elementICMSPart != null) {
                    setarValorJson(eaa0103json, getCampo("245.05-N15","vBC"), obterValorXml(elementICMSPart, "vBC", 2));
                    setarValorJson(eaa0103json, getCampo("245.06-N14","pRedBC"), obterValorXml(elementICMSPart, "pRedBC", 2));
                    setarValorJson(eaa0103json, getCampo("245.07-N16","pICMS"), obterValorXml(elementICMSPart, "pICMS", 2));
                    setarValorJson(eaa0103json, getCampo("245.08-N17","vICMS"), obterValorXml(elementICMSPart, "vICMS", 2));
                    setarValorJson(eaa0103json, getCampo("245.10-N19","pMVAST"), obterValorXml(elementICMSPart, "pMVAST", 2));
                    setarValorJson(eaa0103json, getCampo("245.11-N20","pRedBCST"), obterValorXml(elementICMSPart, "pRedBCST", 2));
                    setarValorJson(eaa0103json, getCampo("245.12-N21","vBCST"), obterValorXml(elementICMSPart, "vBCST", 2));
                    setarValorJson(eaa0103json, getCampo("245.13-N22","pICMSST"), obterValorXml(elementICMSPart, "pICMSST", 2));
                    setarValorJson(eaa0103json, getCampo("245.14-N23","vICMSST"), obterValorXml(elementICMSPart, "vICMSST", 2));
                }

                //Grupo Tributação do ICMSST
                ElementXml elementICMSST = elementICMS.getChildNode("ICMSST");
                if(elementICMSST != null) {
                    setarValorJson(eaa0103json, getCampo("245.20-N26","vBCSTRet"), obterValorXml(elementICMSST, "vBCSTRet", 2));
                    setarValorJson(eaa0103json, getCampo("245.21-N27","vICMSSTRet"), obterValorXml(elementICMSST, "vICMSSTRet", 2));
                    setarValorJson(eaa0103json, getCampo("245.22-N31","vBCSTDest"), obterValorXml(elementICMSST, "vBCSTDest", 2));
                    setarValorJson(eaa0103json, getCampo("245.23-N32","vICMSSTDes"), obterValorXml(elementICMSST, "vICMSSTDes", 2));
                }

                //Grupo Tributação do ICMSSN101
                ElementXml elementICMSSN101 = elementICMS.getChildNode("ICMSSN101");
                if(elementICMSSN101 != null) {
                    setarValorJson(eaa0103json, getCampo("245.27-N29","pCredSN"), obterValorXml(elementICMSSN101, "pCredSN", 2));
                    setarValorJson(eaa0103json, getCampo("245.28-N30","vCredICMSSN"), obterValorXml(elementICMSSN101, "vCredICMSSN", 2));
                }

                //Grupo Tributação do ICMSSN201
                ElementXml elementICMSSN201 = elementICMS.getChildNode("ICMSSN201");
                if(elementICMSSN201 != null) {
                    setarValorJson(eaa0103json, getCampo("245.31-N19","pMVAST"), obterValorXml(elementICMSSN201, "pMVAST", 2));
                    setarValorJson(eaa0103json, getCampo("245.32-N20","pRedBCST"), obterValorXml(elementICMSSN201, "pRedBCST", 2));
                    setarValorJson(eaa0103json, getCampo("245.33-N21","vBCST"), obterValorXml(elementICMSSN201, "vBCST", 2));
                    setarValorJson(eaa0103json, getCampo("245.34-N22","pICMSST"), obterValorXml(elementICMSSN201, "pICMSST", 2));
                    setarValorJson(eaa0103json, getCampo("245.35-N23","vICMSST"), obterValorXml(elementICMSSN201, "vICMSST", 2));
                    setarValorJson(eaa0103json, getCampo("245.36-N29","pCredSN"), obterValorXml(elementICMSSN201, "pCredSN", 2));
                    setarValorJson(eaa0103json, getCampo("245.37-N30","vCredICMSSN"), obterValorXml(elementICMSSN201, "vCredICMSSN", 2));
                }

                //Grupo Tributação do ICMSSN202
                ElementXml elementICMSSN202 = elementICMS.getChildNode("ICMSSN202");
                if(elementICMSSN201 != null) {
                    setarValorJson(eaa0103json, getCampo("245.42-N19","pMVAST"), obterValorXml(elementICMSSN202, "pMVAST", 2));
                    setarValorJson(eaa0103json, getCampo("245.43-N20","pRedBCST"), obterValorXml(elementICMSSN202, "pRedBCST", 2));
                    setarValorJson(eaa0103json, getCampo("245.44-N21","vBCST"), obterValorXml(elementICMSSN202, "vBCST", 2));
                    setarValorJson(eaa0103json, getCampo("245.45-N22","pICMSST"), obterValorXml(elementICMSSN202, "pICMSST", 2));
                    setarValorJson(eaa0103json, getCampo("245.46-N23","vICMSST"), obterValorXml(elementICMSSN202, "vICMSST", 2));
                }

                //Grupo Tributação do ICMSSN500
                ElementXml elementICMSSN500 = elementICMS.getChildNode("ICMSSN500");
                if(elementICMSSN500 != null) {
                    setarValorJson(eaa0103json, getCampo("245.50-N26","vBCSTRet"), obterValorXml(elementICMSSN500, "vBCSTRet", 2));
                    setarValorJson(eaa0103json, getCampo("245.51-N27","vICMSSTRet"), obterValorXml(elementICMSSN500, "vICMSSTRet", 2));
                }

                //Grupo Tributação do ICMSSN900
                ElementXml elementICMSSN900 = elementICMS.getChildNode("ICMSSN900");
                if(elementICMSSN900 != null) {
                    setarValorJson(eaa0103json, getCampo("245.56-N15","vBC"), obterValorXml(elementICMSSN900, "vBC", 2));
                    setarValorJson(eaa0103json, getCampo("245.57-N14","pRedBC"), obterValorXml(elementICMSSN900, "pRedBC", 2));
                    setarValorJson(eaa0103json, getCampo("245.58-N16","pICMS"), obterValorXml(elementICMSSN900, "pICMS", 2));
                    setarValorJson(eaa0103json, getCampo("245.59-N17","vICMS"), obterValorXml(elementICMSSN900, "vICMS", 2));
                    setarValorJson(eaa0103json, getCampo("245.61-N19","pMVAST"), obterValorXml(elementICMSSN900, "pMVAST", 2));
                    setarValorJson(eaa0103json, getCampo("245.62-N20","pRedBCST"), obterValorXml(elementICMSSN900, "pRedBCST", 2));
                    setarValorJson(eaa0103json, getCampo("245.63-N21","vBCST"), obterValorXml(elementICMSSN900, "vBCST", 2));
                    setarValorJson(eaa0103json, getCampo("245.64-N22","pICMSST"), obterValorXml(elementICMSSN900, "pICMSST", 2));
                    setarValorJson(eaa0103json, getCampo("245.65-N23","vICMSST"), obterValorXml(elementICMSSN900, "vICMSST", 2));
                    setarValorJson(eaa0103json, getCampo("245.52-N29","pCredSN"), obterValorXml(elementICMSSN900, "pCredSN", 2));
                    setarValorJson(eaa0103json, getCampo("245.53-N30","vCredICMSSN"), obterValorXml(elementICMSSN900, "vCredICMSSN", 2));
                }

                //O. Imposto sobre Produtos Industrializados - IPI
                ElementXml elementIPI = elementimposto.getChildNode("IPI");
                if(elementIPI != null) {

                    ElementXml elementIPITrib = elementIPI.getChildNode("IPITrib");
                    if(elementIPITrib != null) {
                        setarValorJson(eaa0103json, getCampo("254-O10","vBC"), obterValorXml(elementIPITrib, "vBC", 2));
                        setarValorJson(eaa0103json, getCampo("257-O13","pIPI"), obterValorXml(elementIPITrib, "pIPI", 2));

                        setarValorJson(eaa0103json, getCampo("255-O11","qUnid"), obterValorXml(elementIPITrib, "qUnid", 4));
                        setarValorJson(eaa0103json, getCampo("256-O12","vUnid"), obterValorXml(elementIPITrib, "vUnid", 4));

                        setarValorJson(eaa0103json, getCampo("259-O14","vIPI"), obterValorXml(elementIPITrib, "vIPI", 2));
                    }
                }

                //P. Imposto de Importação - II
                ElementXml elementII = elementimposto.getChildNode("II");
                if(elementII != null) {
                    setarValorJson(eaa0103json, getCampo("263-P02","vIPI"), obterValorXml(elementII, "vBC", 2));
                    setarValorJson(eaa0103json, getCampo("264-P03","vDespAdu"), obterValorXml(elementII, "vDespAdu", 2));
                    setarValorJson(eaa0103json, getCampo("265-P04","vII"), obterValorXml(elementII, "vII", 2));
                    setarValorJson(eaa0103json, getCampo("266-P05","vIOF"), obterValorXml(elementII, "vIOF", 2));
                }

                //Q. PIS
                ElementXml elementPIS = elementimposto.getChildNode("PIS");
                if(elementPIS != null) {

                    ElementXml elementPISAliq = elementPIS.getChildNode("PISAliq");
                    if(elementPISAliq != null) {
                        setarValorJson(eaa0103json, getCampo("270-Q07","vBC"), obterValorXml(elementPISAliq, "vBC", 2));
                        setarValorJson(eaa0103json, getCampo("271-Q08","pPIS"), obterValorXml(elementPISAliq, "pPIS", 2));
                        setarValorJson(eaa0103json, getCampo("272-Q09","vPIS"), obterValorXml(elementPISAliq, "vPIS", 2));
                    }

                    ElementXml elementPISQtde = elementPIS.getChildNode("PISQtde");
                    if(elementPISQtde != null) {
                        setarValorJson(eaa0103json, getCampo("275-Q10","qBCProd"), obterValorXml(elementPISQtde, "qBCProd", 4));
                        setarValorJson(eaa0103json, getCampo("276-Q11","vAliqProd"), obterValorXml(elementPISQtde, "vAliqProd", 4));
                        setarValorJson(eaa0103json, getCampo("277-Q09","vPIS"), obterValorXml(elementPISQtde, "vPIS", 2));
                    }

                    ElementXml elementPISOutr = elementPIS.getChildNode("PISOutr");
                    if(elementPISOutr != null) {
                        setarValorJson(eaa0103json, getCampo("282-Q07","vBC"), obterValorXml(elementPISOutr, "vBC", 2));
                        setarValorJson(eaa0103json, getCampo("283-Q08","pPIS"), obterValorXml(elementPISOutr, "pPIS", 2));
                        setarValorJson(eaa0103json, getCampo("284-Q10","qBCProd"), obterValorXml(elementPISOutr, "qBCProd", 4));
                        setarValorJson(eaa0103json, getCampo("285-Q11","vAliqProd"), obterValorXml(elementPISOutr, "vAliqProd", 4));
                        setarValorJson(eaa0103json, getCampo("286-Q09","vPIS"), obterValorXml(elementPISOutr, "vPIS", 2));
                    }
                }

                //R. PIS ST
                ElementXml elementPISST = elementimposto.getChildNode("PISST");
                if(elementPISST != null) {
                    setarValorJson(eaa0103json, getCampo("288-R02","vBC"), obterValorXml(elementPISST, "vBC", 2));
                    setarValorJson(eaa0103json, getCampo("289-R03","pPIS"), obterValorXml(elementPISST, "pPIS", 2));
                    setarValorJson(eaa0103json, getCampo("290-R04","qBCProd"), obterValorXml(elementPISST, "qBCProd", 4));
                    setarValorJson(eaa0103json, getCampo("291-R05","vAliqProd"), obterValorXml(elementPISST, "vAliqProd", 4));
                    setarValorJson(eaa0103json, getCampo("292-R06","vPIS"), obterValorXml(elementPISST, "vPIS", 2));
                }

                //S. COFINS
                ElementXml elementCOFINS = elementimposto.getChildNode("COFINS");
                if(elementCOFINS != null) {

                    ElementXml elementCOFINSAliq = elementCOFINS.getChildNode("COFINSAliq");
                    if(elementCOFINSAliq != null) {
                        setarValorJson(eaa0103json, getCampo("296-S07","vBC"), obterValorXml(elementCOFINSAliq, "vBC", 2));
                        setarValorJson(eaa0103json, getCampo("297-S08","pCOFINS"), obterValorXml(elementCOFINSAliq, "pCOFINS", 4));
                        setarValorJson(eaa0103json, getCampo("298-S11","vCOFINS"), obterValorXml(elementCOFINSAliq, "vCOFINS", 2));
                    }

                    ElementXml elementCOFINSQtde = elementCOFINS.getChildNode("COFINSQtde");
                    if(elementCOFINSQtde != null) {
                        setarValorJson(eaa0103json, getCampo("301-S09","qBCProd"), obterValorXml(elementCOFINSQtde, "qBCProd", 4));
                        setarValorJson(eaa0103json, getCampo("302-S10","vAliqProd"), obterValorXml(elementCOFINSQtde, "vAliqProd", 4));
                        setarValorJson(eaa0103json, getCampo("303-S11","vCOFINS"), obterValorXml(elementCOFINSQtde, "vCOFINS", 2));
                    }

                    ElementXml elementCOFINSOutr = elementPIS.getChildNode("COFINSOutr");
                    if(elementCOFINSOutr != null) {
                        setarValorJson(eaa0103json, getCampo("308-S07","vBC"), obterValorXml(elementCOFINSOutr, "vBC", 2));
                        setarValorJson(eaa0103json, getCampo("309-S08","pCOFINS"), obterValorXml(elementCOFINSOutr, "pCOFINS", 2));
                        setarValorJson(eaa0103json, getCampo("310-S09","qBCProd"), obterValorXml(elementCOFINSOutr, "qBCProd", 4));
                        setarValorJson(eaa0103json, getCampo("311-S10","vAliqProd"), obterValorXml(elementCOFINSOutr, "vAliqProd", 4));
                        setarValorJson(eaa0103json, getCampo("312-S11","vCOFINS"), obterValorXml(elementCOFINSOutr, "vCOFINS", 2));
                    }
                }

                //T. COFINS ST
                ElementXml elementCOFINSST = elementimposto.getChildNode("COFINSST");
                if(elementCOFINSST != null) {
                    setarValorJson(eaa0103json, getCampo("314-T02","vBC"), obterValorXml(elementCOFINSST, "vBC", 2));
                    setarValorJson(eaa0103json, getCampo("315-T03","pCOFINS"), obterValorXml(elementCOFINSST, "pCOFINS", 2));
                    setarValorJson(eaa0103json, getCampo("316-T04","qBCProd"), obterValorXml(elementCOFINSST, "qBCProd", 4));
                    setarValorJson(eaa0103json, getCampo("317-T05","vAliqProd"), obterValorXml(elementCOFINSST, "vAliqProd", 4));
                    setarValorJson(eaa0103json, getCampo("318-T06","vCOFINS"), obterValorXml(elementCOFINSST, "vCOFINS", 2));
                }

                //U. ISSQN
                ElementXml elementISSQN = elementimposto.getChildNode("ISSQN");
                if(elementISSQN != null) {
                    setarValorJson(eaa0103json, getCampo("320-U02","vBC"), obterValorXml(elementISSQN, "vBC", 2));
                    setarValorJson(eaa0103json, getCampo("321-U03","vAliq"), obterValorXml(elementISSQN, "vAliq", 2));
                    setarValorJson(eaa0103json, getCampo("322-U04","vISSQN"), obterValorXml(elementISSQN, "vISSQN", 2));
                }

                eaa01.addToEaa0103s(eaa0103)
            }
        }

        //W. Total da NF-e
        ElementXml elementtotal = elementInfNFe.getChildNode("total");

        ElementXml elementICMSTot = elementtotal.getChildNode("ICMSTot");

        setarValorJson(eaa01json, getCampo("328-W03","vBC"), obterValorXml(elementICMSTot, "vBC", 2));
        setarValorJson(eaa01json, getCampo("329-W04","vICMS"), obterValorXml(elementICMSTot, "vICMS", 2));
        setarValorJson(eaa01json, getCampo("330-W05","vBCST"), obterValorXml(elementICMSTot, "vBCST", 2));
        setarValorJson(eaa01json, getCampo("331-W06","vST"), obterValorXml(elementICMSTot, "vST", 2));
        setarValorJson(eaa01json, getCampo("332-W07","vProd"), obterValorXml(elementICMSTot, "vProd", 2));
        setarValorJson(eaa01json, getCampo("333-W08","vFrete"), obterValorXml(elementICMSTot, "vFrete", 2));
        setarValorJson(eaa01json, getCampo("334-W09","vSeg"), obterValorXml(elementICMSTot, "vSeg", 2));
        setarValorJson(eaa01json, getCampo("335-W10","vDesc"), obterValorXml(elementICMSTot, "vDesc", 2));
        setarValorJson(eaa01json, getCampo("336-W11","vII"), obterValorXml(elementICMSTot, "vII", 2));
        setarValorJson(eaa01json, getCampo("337-W12","vIPI"), obterValorXml(elementICMSTot, "vIPI", 2));
        setarValorJson(eaa01json, getCampo("338-W13","vPIS"), obterValorXml(elementICMSTot, "vPIS", 2));
        setarValorJson(eaa01json, getCampo("339-W14","vCOFINS"), obterValorXml(elementICMSTot, "vCOFINS", 2));
        setarValorJson(eaa01json, getCampo("340-W15","vOutro"), obterValorXml(elementICMSTot, "vOutro", 2));
        setarValorJson(eaa01json, getCampo("341-W16","vNF"), obterValorXml(elementICMSTot, "vNF", 2));
        setarValorJson(eaa01json, getCampo("341a-W16a","vTotTrib"), obterValorXml(elementICMSTot, "vTotTrib", 2));

        ElementXml elementISSQNtot = elementtotal.getChildNode("ISSQNtot");

        if(elementISSQNtot != null) {
            setarValorJson(eaa01json, getCampo("343-W18","vServ"), obterValorXml(elementISSQNtot, "vServ", 2));
            setarValorJson(eaa01json, getCampo("344-W19","vBC"), obterValorXml(elementISSQNtot, "vBC", 2));
            setarValorJson(eaa01json, getCampo("345-W20","vISS"), obterValorXml(elementISSQNtot, "vISS", 2));
            setarValorJson(eaa01json, getCampo("346-W21","vPIS"), obterValorXml(elementISSQNtot, "vPIS", 2));
            setarValorJson(eaa01json, getCampo("347-W22","vCOFINS"), obterValorXml(elementISSQNtot, "vCOFINS", 2));
        }

        ElementXml elementretTrib = elementtotal.getChildNode("retTrib");

        if(elementretTrib != null) {
            setarValorJson(eaa01json, getCampo("349-W24","vRetPIS"), obterValorXml(elementretTrib, "vRetPIS", 2));
            setarValorJson(eaa01json, getCampo("350-W25","vRetCOFINS"), obterValorXml(elementretTrib, "vRetCOFINS", 2));
            setarValorJson(eaa01json, getCampo("351-W26","vRetCSLL"), obterValorXml(elementretTrib, "vRetCSLL", 2));
            setarValorJson(eaa01json, getCampo("352-W27","vBCIRRF"), obterValorXml(elementretTrib, "vBCIRRF", 2));
            setarValorJson(eaa01json, getCampo("353-W28","vIRRF"), obterValorXml(elementretTrib, "vIRRF", 2));
            setarValorJson(eaa01json, getCampo("354-W29","vBCRetPrev"), obterValorXml(elementretTrib, "vBCRetPrev", 2));
            setarValorJson(eaa01json, getCampo("355-W30","vRetPrev"), obterValorXml(elementretTrib, "vRetPrev", 2));
        }

        //X. Informações do Transporte da NF-e
        ElementXml elementtransp = elementInfNFe.getChildNode("transp");

//        List<ElementXml> vol = elementtransp.getChildNodes("vol");
//        if(vol != null && vol.size() > 0) {
//            for(ElementXml elementnvol : vol) {
//                setarValorJson(eaa01json, getCampo("382-X27","qVol"), obterValorXml(elementnvol, "qVol", 0));
//                setarValorJson(eaa01json, getCampo("386-X31","pesoL"), obterValorXml(elementnvol, "pesoL", 3));
//                setarValorJson(eaa01json, getCampo("387-X32","pesoB"), obterValorXml(elementnvol, "pesoB", 3));
//
//                Eaa0103 eaa0103 = obterItemDoDocumentoPeloGtin(eaa01, 1);
//                if(eaa0103 != null) {
//                    TableMap eaa0103json = eaa0103.getEaa0103json();
//
//                    setarValorJson(eaa0103json, getCampo("382-X27","qVol"), obterValorXml(elementnvol, "qVol", 2));
//                    setarValorJson(eaa0103json, getCampo("386-X31","pesoL"), obterValorXml(elementnvol, "pesoL", 2));
//                    setarValorJson(eaa0103json, getCampo("387-X32","pesoB"), obterValorXml(elementnvol, "pesoB", 2));
//                }
//            }
//        }

        //Z. Informações Adicionais da NF-e
        ElementXml elementinfAdic = elementInfNFe.getChildNode("infAdic");
        if(elementinfAdic != null) {
            String infAdFisco = elementinfAdic.getChildValue("infAdFisco");
            eaa01.setEaa01obsFisco(infAdFisco);

            String infCpl = elementinfAdic.getChildValue("infCpl");
            eaa01.setEaa01obsContrib(infCpl);
        }

        //Protocolo da NF-e
        ElementXml elementprotNFe = elementXmlNfe.getChildNode("protNFe");
        if(elementprotNFe != null) {
            ElementXml elementinfProt = elementprotNFe.getChildNode("infProt");
            if(elementinfProt != null) {
                String strDhRecbto = elementinfProt.getChildValue("dhRecbto");
                OffsetDateTime odtInstanceAtOffset = OffsetDateTime.parse(strDhRecbto);
                LocalDateTime dhRecbto = odtInstanceAtOffset.toLocalDateTime();
                eaa01.setEaa01nfeData(dhRecbto.toLocalDate());
                eaa01.setEaa01nfeHora(dhRecbto.toLocalTime());

                String nProt = elementinfProt.getChildValue("nProt");
                eaa01.setEaa01nfeProt(nProt);

                Integer cStat = Integer.parseInt(elementinfProt.getChildValue("cStat"));
                eaa01.setEaa01nfeCod(cStat);

                String xMotivo = elementinfProt.getChildValue("xMotivo");
                eaa01.setEaa01nfeDescr(xMotivo);

                String chave = elementinfProt.getChildValue("chNFe");
                eaa01.setEaa01nfeChave(chave)

                eaa01.setEaa01nfeStat(3);
            }
        }
        srfService.executarFormulaSRFCalculoDocumento(new FormulaSRFCalculoDocumentoDto(eaa01.eaa01pcd.abd01frmItem, eaa01.eaa01pcd.abd01frmDoc, eaa01, null, "SRF1002", true));
        srfService.gravarDocumento(eaa01);
    }
    private boolean verificarDocumentoSalvo(){
        Eaa01 eaa01gravado;
        ElementXml elementProtNfe = elementXmlNfe.getChildNode("protNFe");
        if(elementProtNfe != null){
            ElementXml elementInfProt = elementProtNfe.getChildNode("infProt");
            if(elementInfProt != null){
                String chaveNfe = elementInfProt.getChildValue("chNFe");
                eaa01gravado = getSession().createCriteria(Eaa01.class).addWhere(Criterions.eq("eaa01nfeChave", chaveNfe)).get(ColumnType.ENTITY);
            }
        }

        return eaa01gravado != null;
    }

    private void carregarXml(String xml) {
        if (xml == null || xml.trim().isEmpty()) {
            throw new ValidacaoException("XML da nota não informado.");
        }

        // BOM ou espaço antes do <?xml gera "Content is not allowed in prolog"
        xml = xml.replaceFirst("^\\uFEFF", "").trim();

        try {
            elementXmlNfe  = XMLConverter.string2Element(xml);
            xmlOriginal = xml;
        } catch (RuntimeException e) {
            // O XMLConverter embrulha o erro do parser: a mensagem útil está na causa
            String motivo = e.getCause() != null ? e.getCause().getMessage() : e.getMessage();
            throw new ValidacaoException("XML da nota inválido: " + motivo);
        }
    }

    private void selecionarAlinhamento(String codigo) {
        if (codigo != null && codigo.length() > 0) {
            if (alinhamento == null) {
                alinhamento = new HashMap();
            }

            List<Aba6001> aba6001s = getSession().createCriteria(Aba6001.class)
                    .addJoin(Joins.fetch("aba6001alin").left(false).alias("aba60"))
                    .addJoin(Joins.fetch("aba6001cpoVlr").left(true).alias("aah02"))
                    .addWhere(Criterions.eq("aba60codigo", codigo))
                    .addWhere(this.samWhere.getCritPadrao(Aba60.class))
                    .getList(ColumnType.ENTITY);

            if (!Utils.isEmpty(aba6001s)) {
                for(Aba6001 aba6001 : aba6001s) {
                    if (aba6001.getAba6001cpoVlr() != null) {
                        String key = StringUtils.concat(new Object[]{codigo, "-", aba6001.getAba6001reg().toUpperCase(), "-", aba6001.getAba6001campo().toUpperCase()});
                        alinhamento.put(key, aba6001.getAba6001cpoVlr().getAah02nome());
                    }
                }

            }
        }
    }

    private Abe01 buscarEntidade(ElementXml elementDest){
        if(elementDest == null) throw new ValidacaoException("Destinatário (dest) não encontrado no XML informado");

        String ni = elementDest.getChildValue("CNPJ");
        if(ni == null || ni.trim().isEmpty()) ni = elementDest.getChildValue("CPF");

        if(ni == null || ni.trim().isEmpty()) throw new ValidacaoException("Não foi encontrado CPF/CNPJ do destinatário no XML informado");

        Abe01 abe01 = buscarEntidade(ni);
        if(abe01 == null) abe01 = cadastrarEntide(elementDest);

        return abe01
    }

    // O try/catch fica só na busca da entidade: erros do cadastro (município, país...) sobem com a própria mensagem
    private Abe01 buscarEntidade(String ni){
        try{
            return getSession().createCriteria(Abe01.class)
                    .addWhere(Criterions.eq("abe01ni", formatarNI(ni)))
                    .addWhere(this.samWhere.getCritPadrao(Abe01.class))
                    .get(ColumnType.ENTITY);
        } catch (Exception e){
            throw new ValidacaoException("Falha ao buscar entidade do documento (CPF/CNPJ " + formatarNI(ni) + "): " + e.getMessage())
        }
    }

    // O XML traz só os dígitos; no SAM o abe01ni é gravado com máscara
    private String formatarNI(String ni){
        if(ni == null) return null;

        String digitos = ni.replaceAll("[^0-9]", "");

        if(digitos.length() == 11){
            return digitos.substring(0, 3) + "." + digitos.substring(3, 6) + "." + digitos.substring(6, 9) + "-" + digitos.substring(9, 11);
        }

        if(digitos.length() == 14){
            return digitos.substring(0, 2) + "." + digitos.substring(2, 5) + "." + digitos.substring(5, 8) + "/" + digitos.substring(8, 12) + "-" + digitos.substring(12, 14);
        }

        return ni;
    }

    private Abe01 cadastrarEntide(ElementXml elementDest){
        ElementXml elementCNPJ = elementDest.getChildNode("CNPJ");
        ElementXml elementCPF = elementDest.getChildNode("CPF");
        ElementXml elementEnderDest = elementDest.getChildNode("enderDest");

        // Dados Principais
        Integer ti = elementDest.getChildNode("CNPJ") != null ? 0 : elementDest.getChildNode("CPF") != null ? 1 : 2;
        String ni = ti == 0 ? elementDest.getChildValue("CNPJ") : elementDest.getChildValue("CPF");
        String nomeEntidade = elementDest.getChildValue("xNome");

        // Endereço
        String endereco = elementEnderDest.getChildValue("xLgr");
        String numero = elementEnderDest.getChildValue("nro");
        String bairro = elementEnderDest.getChildValue("xBairro");
        String codMun = elementEnderDest.getChildValue("cMun");
        String nomeMun = elementEnderDest.getChildValue("xMun");
        String CEP = elementEnderDest.getChildValue("CEP");
        String cPais = elementEnderDest.getChildValue("cPais");
        String fone = elementEnderDest.getChildValue("fone");
        Abe01 abe01 = criarAbe01(nomeEntidade, ti, ni);

        if(elementEnderDest != null){
            Abe0101 abe0101 = criarAbe0101(abe01, endereco, numero, bairro, codMun, nomeMun, CEP, cPais, fone);

            abe01.addToAbe0101s(abe0101)

        }

        getSession().persist(abe01);

        return abe01;

    }
    private Abe01 criarAbe01(String nomeEntidade, Integer ti, String ni){
        Abe01 abe01 = new Abe01();
        abe01.abe01codigo = buscarCodigoEntidade();
        String nome = nomeEntidade != null ? nomeEntidade.trim() : "";
        abe01.abe01na = nome.substring(0, Math.min(nome.length(), 40));
        abe01.abe01nome = nome.substring(0, Math.min(nome.length(), 60));
        abe01.abe01ti = ti;
        abe01.abe01ni = formatarNI(ni);
        abe01.abe01cli = 1;
        abe01.abe01for = 0;
        abe01.abe01trans = 0;
        abe01.abe01rep = 0;
        abe01.abe01gc = getSession().createCriteria(Aac01.class).addWhere(Criterions.eq("aac01id", 1322578)).get(ColumnType.ENTITY);
        abe01.abe01contribIcms = 0;
        abe01.abe01consOperCbk = 0;
        abe01.abe01govTipo = 0;
        abe01.abe01govRed = 0;

        return abe01;
    }
    private Abe0101 criarAbe0101(Abe01 abe01, String endereco, String numero, String bairro, String codMun, String nomeMun, String CEP, String cPais, String fone){
        Abe0101 abe0101 = new Abe0101();
        abe0101.abe0101ent = abe01;
        abe0101.abe0101endereco = endereco;
        abe0101.abe0101numero = numero;
        abe0101.abe0101bairro = bairro;
        abe0101.abe0101municipio = buscarMunicipio(codMun, nomeMun);
        abe0101.abe0101cep = CEP;
        abe0101.abe0101pais = buscarPais(cPais);
        abe0101.abe0101fone1 = fone;
        abe0101.abe0101ti = 0;
        abe0101.abe0101principal = 1;
        abe0101.abe0101entrega = 0;
        abe0101.abe0101cobranca = 0;
        abe0101.abe0101outros = 0;

        return abe0101;
    }
    private String buscarCodigoEntidade(){
        String sql = "SELECT LPAD(\n" +
                "    (COALESCE(MAX(abe01codigo::BIGINT), 700000000) + 1)::TEXT,\n" +
                "    10,\n" +
                "    '0'\n" +
                ") AS proximo_codigo\n" +
                "FROM abe01\n" +
                "WHERE abe01codigo ~ '^07[0-9]{8}\$'"

        return getSession().createQuery(sql).getUniqueResult(ColumnType.STRING);
    }
    // Um mesmo código IBGE pode estar em mais de um município (ex.: distritos como Pinheiros, de São Paulo),
    // então filtra também pelo nome (xMun), ignorando acentos, maiúsculas e pontuação.
    private Aag0201 buscarMunicipio(String codMun, String nomeMun){
        if(codMun == null || codMun.trim().isEmpty()) throw new ValidacaoException("Código IBGE do município do destinatário não informado no XML.");

        List<Aag0201> municipios = getSession().createCriteria(Aag0201.class)
                .addWhere(Criterions.eq("aag0201ibge", codMun.trim()))
                .getList(ColumnType.ENTITY);

        String descricao = "código IBGE " + codMun + (nomeMun != null ? " e nome " + nomeMun : "");

        if(Utils.isEmpty(municipios)) throw new ValidacaoException("Município com código IBGE " + codMun + " não encontrado no cadastro de municípios.");

        String nomeXml = normalizarNome(nomeMun);
        List<Aag0201> encontrados = municipios.findAll { Aag0201 aag0201 -> normalizarNome(aag0201.aag0201nome) == nomeXml };

        if(encontrados.size() == 0) throw new ValidacaoException("Município com " + descricao + " não encontrado no cadastro de municípios.");
        if(encontrados.size() > 1) throw new ValidacaoException("Existe mais de um município cadastrado com " + descricao + ".");

        return encontrados.get(0);
    }

    private String normalizarNome(String nome){
        if(nome == null) return "";
        return Normalizer.normalize(nome, Normalizer.Form.NFD)
                .replaceAll("\\p{M}", "")
                .replaceAll("[^A-Za-z0-9]", "")
                .toUpperCase();
    }
    private Aag01 buscarPais(String cPais){
        return getSession().createCriteria(Aag01.class).addWhere(Criterions.eq("aag01ibge", cPais)).get(ColumnType.ENTITY);
    }

    private BigDecimal obterValorXml(ElementXml element, String nomeTagXml, int casasDecimais) {
        String conteudo = element.getChildValue(nomeTagXml);
        BigDecimal valor = conteudo == null ? BigDecimal.ZERO : new BigDecimal(conteudo);
        return round(valor, casasDecimais);
    }

    private BigDecimal round(BigDecimal valor, int casasDecimais) {
        BigDecimal valorArredondado = valor.setScale(casasDecimais, RoundingMode.HALF_EVEN);
        return valorArredondado;
    }

    private void setarValorJson(TableMap json, String nomeCampo, BigDecimal valor) {
        if(json == null) return;
        if(nomeCampo == null) return;
        if(!json.containsKey(nomeCampo)) return;
        json.put(nomeCampo, valor);
    }

    // Cadastro B2B (abe10) da entidade CODIGO_ENTIDADE_B2B, onde ficam os códigos de item do fornecedor
    private Abe10 buscarCadastroB2B(String numDoc) {
        Abe10 abe10;
        try{
            abe10 = getSession().createCriteria(Abe10.class)
                    .addJoin(Joins.fetch("abe10ent").left(false).alias("abe01"))
                    .addWhere(Criterions.eq("abe01codigo", CODIGO_ENTIDADE_B2B))
                    .addWhere(this.samWhere.getCritPadrao(Abe10.class))
                    .get(ColumnType.ENTITY);
        } catch(Exception e){
            throw new ValidacaoException("Falha ao buscar o cadastro B2B da entidade " + CODIGO_ENTIDADE_B2B + " (documento " + numDoc + "): " + e.getMessage());
        }

        if(abe10 == null) throw new ValidacaoException("Não foi encontrado cadastro B2B para a entidade " + CODIGO_ENTIDADE_B2B + " (documento " + numDoc + ").");

        return abe10;
    }

    // Busca o item do SAM (abe1001item) vinculado ao código do fornecedor (cProd) no cadastro B2B
    private Abm01 buscarItemPeloCodigoB2B(Abe10 abe10, String cProd, Integer nItem, String numDoc) {
        if(cProd == null || cProd.trim().isEmpty()) throw new ValidacaoException("Código do produto (cProd) não informado no item " + nItem + " do documento " + numDoc);
        cProd = cProd.trim();

        List<Abe1001> abe1001s;
        try{
            abe1001s = getSession().createCriteria(Abe1001.class)
                    .addJoin(Joins.fetch("abe1001item").left(true).alias("abm01"))
                    .addWhere(Criterions.eq("abe1001conf", abe10.abe10id))
                    .addWhere(Criterions.eq("abe1001codigo", cProd))
                    .getList(ColumnType.ENTITY);
        } catch(Exception e){
            throw new ValidacaoException("Falha ao buscar o item " + nItem + " (código " + cProd + ") no cadastro B2B da entidade " + CODIGO_ENTIDADE_B2B + " (documento " + numDoc + "): " + e.getMessage());
        }

        if(abe1001s == null || abe1001s.isEmpty()) throw new ValidacaoException("Item " + nItem + " do documento " + numDoc + " não encontrado no cadastro B2B da entidade " + CODIGO_ENTIDADE_B2B + " pelo código do fornecedor: " + cProd);
        if(abe1001s.size() > 1) throw new ValidacaoException("O código do fornecedor " + cProd + " (item " + nItem + " do documento " + numDoc + ") está cadastrado mais de uma vez no cadastro B2B da entidade " + CODIGO_ENTIDADE_B2B);

        Abm01 abm01 = abe1001s.get(0).abe1001item;
        if(abm01 == null || abm01.abm01id == null) throw new ValidacaoException("O código do fornecedor " + cProd + " (item " + nItem + " do documento " + numDoc + ") está no cadastro B2B da entidade " + CODIGO_ENTIDADE_B2B + ", mas sem item do SAM vinculado.");

        return abm01;
    }

    private String getCampo(String registro, String campo) {
        return getCampo((String)null, registro, campo);
    }

    private String getCampo(String codAlinhamento, String registro, String campo) {
        if (registro != null && campo != null) {
            if (codAlinhamento == null && alinhamento != null && !alinhamento.isEmpty()) {
                String key = (String)alinhamento.keySet().stream().findAny().get();
                if (key != null) {
                    codAlinhamento = StringUtils.substringBeforeFirst(key, "-");
                }
            }

            String key = StringUtils.concat(new Object[]{codAlinhamento, "-", registro.toUpperCase(), "-", campo.toUpperCase()});
            return alinhamento != null && alinhamento.containsKey(key) ? (String)alinhamento.get(key) : null;
        } else {
            return null;
        }
    }


}