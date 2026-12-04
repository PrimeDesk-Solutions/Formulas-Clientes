package Atilatte.food2c.formulas;

import java.time.LocalDate

import org.apache.poi.ss.usermodel.Row
import org.apache.poi.xssf.usermodel.XSSFRow
import org.apache.poi.xssf.usermodel.XSSFSheet
import org.apache.poi.xssf.usermodel.XSSFWorkbook
import org.springframework.web.multipart.MultipartFile

import br.com.multiorm.ColumnType
import br.com.multiorm.criteria.criterion.Criterions
import br.com.multiorm.criteria.join.Joins
import br.com.multitec.utils.DateUtils
import br.com.multitec.utils.xml.ElementXml
import sam.dicdados.FormulaTipo;
import sam.dto.srf.FormulaSRFCalculoDocumentoDto
import sam.model.entities.aa.Aah01
import sam.model.entities.ab.Abb01
import sam.model.entities.ab.Abd01
import sam.model.entities.ab.Abe01
import sam.model.entities.ab.Abe10
import sam.model.entities.ab.Abe1001
import sam.model.entities.ab.Abe30
import sam.model.entities.ab.Abe40
import sam.model.entities.ab.Abm01
import sam.model.entities.ea.Eaa01
import sam.model.entities.ea.Eaa0103
import sam.server.samdev.formula.FormulaBase;
import sam.server.srf.service.SRFService

public class SCV_Importar_XLSX_Saida_Food2C extends FormulaBase {

    private static final String CODIGO_ENTIDADE_B2B = "0105613001"; // Entidade dona do cadastro B2B (abe10) com os códigos de item do fornecedor

    private Long abd01id;
    private LocalDate data;
    private MultipartFile arquivo;

    @Override
    public FormulaTipo obterTipoFormula() {
        return FormulaTipo.IMPORTAR_DOCUMENTOS;
    }

    @Override
    public void executar() {
        abd01id = get("abd01id");
        data = get("data");
        arquivo = get("arquivo");

        List<Eaa01> eaa01s = new ArrayList<>();

        SRFService srfService = instanciarService(SRFService.class);

        InputStream is = arquivo.getInputStream();

        XSSFWorkbook workbook = new XSSFWorkbook(is);

        XSSFSheet sheet = workbook.getSheetAt(0);

        int indexDoc = -1;
        Iterator<Row> rowIterator = sheet.iterator();
        int seqItem = 0;
        Abe10 abe10 = null; // Cadastro B2B: buscado na primeira linha de item
        while(rowIterator.hasNext()) {
            Row row = rowIterator.next();

            String registro = row.getCell(0).getStringCellValue();

            if(registro == null || registro.length() == 0) break;

            if(registro == "01" || registro == "02"){
                if(registro == "01") { // 01 - "cabeça" do documento
                    if(indexDoc >= 0) {
                        Eaa01 eaa01 = eaa01s.get(indexDoc);
                        srfService.executarFormulaSRFCalculoDocumento(new FormulaSRFCalculoDocumentoDto(eaa01.eaa01pcd.abd01frmItem, eaa01.eaa01pcd.abd01frmDoc, eaa01, null, "SCV2002", true));
                        srfService.comporFinanceiroContabilidadeSeVazios(eaa01);
                    }

                    indexDoc++;

                    String aah01codigo = row.getCell(1).getStringCellValue();
                    String abe01codigo = row.getCell(2).getStringCellValue();
                    String abd01codigo = row.getCell(3).getStringCellValue();

                    Aah01 aah01 = getSession().createCriteria(Aah01.class)
                            .addWhere(Criterions.eq("aah01codigo", aah01codigo))
                            .get();

                    if(aah01 == null) interromper("Tipo de documento " + aah01codigo + " não encontrado.");

                    Abe01 abe01 = getSession().createCriteria(Abe01.class)
                            .addWhere(Criterions.eq("abe01codigo", abe01codigo))
                            .addWhere(getSamWhere().getCritPadrao(Abe01.class))
                            .get();

                    if(abe01 == null) interromper("Entidade " + abe01codigo + " não encontrada.");

                    Abd01 abd01 = getSession().createCriteria(Abd01.class)
                            .addWhere(Criterions.eq("abd01codigo", abd01codigo))
                            .addWhere(getSamWhere().getCritPadrao(Abd01.class))
                            .get();

                    if(abd01 == null) interromper("PCD " + abd01codigo + " não encontrado.");

                    if(abd01.abd01frmItem == null) interromper("Não foi encontrada a fórmula de cálculo de itens no PCD " + abd01codigo + ".");

                    if(abd01.abd01frmDoc == null) interromper("Não foi encontrada a fórmula de cálculo de documento no PCD " + abd01codigo + ".");

                    Eaa01 eaa01 = srfService.comporDocumentoPadrao(abe01.abe01id, abd01.abd01id, null);

                    Abb01 abb01 = eaa01.eaa01central;

                    abb01.abb01data = LocalDate.now();
                    abb01.abb01operAutor = "SCV3002";

                    eaa01s.add(eaa01);
                }else { // 02 - item do documento
                    seqItem++
                    Eaa01 eaa01 = eaa01s.get(indexDoc);

                    int eaa0103seq = seqItem
                    Integer eaa0103tipo = 1
                    String eaa0103codigo = row.getCell(1).getStringCellValue();
                    BigDecimal eaa0103qtComl = new BigDecimal(row.getCell(2).getNumericCellValue())//new BigDecimal(row.getCell(2).getStringCellValue().replace(",", "."));

                    //BigDecimal eaa0103unit = new BigDecimal(row.getCell(4).getStringCellValue());

                    // O código da planilha é o código do fornecedor: o item do SAM é obtido pelo cadastro B2B (abe10/abe1001)
                    if(abe10 == null) abe10 = buscarCadastroB2B();
                    Abm01 abm01 = buscarItemPeloCodigoB2B(abe10, eaa0103codigo, row.getRowNum() + 1);

                    Eaa0103 eaa0103 = srfService.comporItemDoDocumentoPadrao(eaa01, abm01.abm01id);

                    eaa0103.eaa0103seq = eaa0103seq;
                    eaa0103.eaa0103qtComl = eaa0103qtComl;
                    //eaa0103.eaa0103unit = eaa0103unit;

                    eaa01.addToEaa0103s(eaa0103);
                }
            }
        }
        if(indexDoc >= 0) {
            Eaa01 eaa01 = eaa01s.get(indexDoc);
            srfService.executarFormulaSRFCalculoDocumento(new FormulaSRFCalculoDocumentoDto(eaa01.eaa01pcd.abd01frmItem, eaa01.eaa01pcd.abd01frmDoc, eaa01, null, "SCV3002", true));
            srfService.comporFinanceiroContabilidadeSeVazios(eaa01);
        }

        put("eaa01s", eaa01s);
    }

    // Cadastro B2B (abe10) da entidade CODIGO_ENTIDADE_B2B, onde ficam os códigos de item do fornecedor
    private Abe10 buscarCadastroB2B() {
        Abe10 abe10 = null;
        try{
            abe10 = getSession().createCriteria(Abe10.class)
                    .addJoin(Joins.fetch("abe10ent").left(false).alias("abe01"))
                    .addWhere(Criterions.eq("abe01codigo", CODIGO_ENTIDADE_B2B))
                    .addWhere(getSamWhere().getCritPadrao(Abe10.class))
                    .get(ColumnType.ENTITY);
        } catch(Exception e){
            interromper("Falha ao buscar o cadastro B2B da entidade " + CODIGO_ENTIDADE_B2B + ": " + e.getMessage());
        }

        if(abe10 == null) interromper("Não foi encontrado cadastro B2B para a entidade " + CODIGO_ENTIDADE_B2B + ".");

        return abe10;
    }

    // Busca o item do SAM (abe1001item) vinculado ao código do fornecedor no cadastro B2B
    private Abm01 buscarItemPeloCodigoB2B(Abe10 abe10, String codigoFornecedor, Integer linha) {
        if(codigoFornecedor == null || codigoFornecedor.trim().isEmpty()) interromper("Código do item não informado na linha " + linha + " da planilha.");
        codigoFornecedor = codigoFornecedor.trim();

        List<Abe1001> abe1001s = null;
        try{
            abe1001s = getSession().createCriteria(Abe1001.class)
                    .addJoin(Joins.fetch("abe1001item").left(true).alias("abm01"))
                    .addWhere(Criterions.eq("abe1001conf", abe10.abe10id))
                    .addWhere(Criterions.eq("abe1001codigo", codigoFornecedor))
                    .getList(ColumnType.ENTITY);
        } catch(Exception e){
            interromper("Falha ao buscar o item " + codigoFornecedor + " (linha " + linha + ") no cadastro B2B da entidade " + CODIGO_ENTIDADE_B2B + ": " + e.getMessage());
        }

        if(abe1001s == null || abe1001s.isEmpty()) interromper("Item da linha " + linha + " não encontrado no cadastro B2B da entidade " + CODIGO_ENTIDADE_B2B + " pelo código do fornecedor: " + codigoFornecedor);
        if(abe1001s.size() > 1) interromper("O código do fornecedor " + codigoFornecedor + " (linha " + linha + ") está cadastrado mais de uma vez no cadastro B2B da entidade " + CODIGO_ENTIDADE_B2B);

        Abm01 abm01 = abe1001s.get(0).abe1001item;
        if(abm01 == null || abm01.abm01id == null) interromper("O código do fornecedor " + codigoFornecedor + " (linha " + linha + ") está no cadastro B2B da entidade " + CODIGO_ENTIDADE_B2B + ", mas sem item do SAM vinculado.");

        return abm01;
    }

    /*
     *
        XLSX de Exemplo
        Foram consideradas que todas as células estão devidamente configuradas como String

        Registro 01 - "cabeça" do documento
        |01|aah01codigo|abb01data|abe01codigo|abd01codigo|

        Registro 02 - itens
        |02|eaa0103seq|eaa0103tipo|eaa0103codigo|eaa0103qtComl|eaa0103unit|

        |01|011|1|11/12/2020|0100001000|10001|003|103|
        |02|1|0|0101001|1.000000|5.000000|
        |01|011|14|14/05/2021|0100001000|10050|003|103|
        |02|1|0|0101001|5.000000|10.000000|
        |02|2|0|0101002|3.000000|3.000000|
        |01|011|15|14/05/2021|0100001000|10050|003|103|
        |02|1|0|0101001|6.000000|2.000000|
        |02|2|0|0101002|1.000000|1.000000|
        |01|011|21|21/10/2021|0100001000|10001|001|001|
        |02|1|1|30001|5.000000|13.000000|
        |01|011|22|21/10/2021|0100001000|10001|||
        |02|1|1|30001|3.000000|10.000000|
        |01|011|23|25/10/2021|0100001000|10050|003|103|
        |02|1|0|0102001|5.000000|5.200000|
        |02|2|0|0102002|5.000000|2.300000|
        |02|3|0|0102003|5.000000|3.500000|
        |02|4|0|0102004|5.000000|10.000000|
        |02|5|0|0102005|5.000000|8.000000|
        |02|6|0|0102006|5.000000|2.850000|
        |02|7|0|0102007|5.000000|3.000000|
        |02|8|0|0102008|5.000000|4.200000|
        |02|9|0|0101001|5.000000|2.500000|
        |02|10|0|0101002|5.000000|10.000000|
        |02|11|0|0101003|5.000000|3.200000|
        |02|12|0|0101004|5.000000|1.580000|
        |02|13|0|0101005|5.000000|2.950000|
        |01|011|24|25/10/2021|0100001000|10050|003|103|
        |02|1|2|0102|4.000000|18.650000|
        |02|2|2|0103|4.000000|3.500000|
        |02|3|2|0101|4.000000|6.700000|
        |01|011|148|04/11/2021|0100001000|10003|||
        |02|1|1|30001|1.000000|30.000000|
        |01|011|149|04/11/2021|0100001000|10003|||
        |02|1|1|30001|1.000000|35.000000|
        |01|011|152|29/11/2021|0100001000|10001|||
        |02|1|1|01001|10.000000|5.000000|
     *
     */

}
//meta-sis-eyJ0aXBvIjoiZm9ybXVsYSIsImZvcm11bGF0aXBvIjoiNjYifQ==
//meta-sis-eyJ0aXBvIjoiZm9ybXVsYSIsImZvcm11bGF0aXBvIjoiNjYifQ==