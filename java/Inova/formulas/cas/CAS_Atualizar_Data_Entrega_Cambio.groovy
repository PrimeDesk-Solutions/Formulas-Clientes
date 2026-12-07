package Inova.formulas.cas

import br.com.multitec.utils.ValidacaoException
import br.com.multitec.utils.collections.TableMap
import sam.model.entities.ab.Aba20
import sam.model.entities.ab.Aba2001
import sam.model.entities.aa.Aag10
import sam.model.entities.ea.Eaa01
import sam.model.entities.ea.Eaa0103
import org.apache.commons.io.FileUtils
import org.springframework.web.multipart.MultipartFile
import br.com.multiorm.ColumnType
import br.com.multiorm.criteria.criterion.Criterions
import br.com.multitec.utils.TextFileLeitura
import sam.dicdados.FormulaTipo
import sam.server.samdev.formula.FormulaBase

import java.time.LocalDate
import java.time.format.DateTimeFormatter

/**
 * Atualiza a data de entrega dos itens (eaa0103dtEntrega), a data do câmbio (eaa01json.data_cambio) e a moeda (eaa01moeda) de documentos.
 * Layout do arquivo (separado por pipe): TIPO_DOCUMENTO|NUMERO_DOCUMENTO|DATA_ENTREGA|DATA_CAMBIO|MOEDA
 * O documento (Eaa01) é localizado pelo código do tipo de documento (aah01codigo) e pelo número (abb01num).
 * A moeda é localizada pelo código (aag10codigo).
 * Datas aceitas: dd/MM/yyyy, yyyy-MM-dd ou yyyyMMdd. Campo em branco não altera o campo correspondente.
 */
public class CAS_Atualizar_Data_Entrega_Cambio extends FormulaBase{
    private MultipartFile arquivo;

    @Override
    public FormulaTipo obterTipoFormula() {
        return FormulaTipo.CAS_IMPORTAR_DADOS;
    }

    @Override
    public void executar() {
        arquivo = get("arquivo");
        leituraePersistBanco()
    }

    private void leituraePersistBanco() {
        File file = File.createTempFile(UUID.randomUUID().toString(), "txt");
        arquivo.transferTo(file);

        List<String> registros = FileUtils.readLines(file, "UTF-8");

        TextFileLeitura txt = new TextFileLeitura(registros, "|");
        List<String> mensagens = new ArrayList<>();

        int linha = 1;
        while (txt.nextLine()){
            linha++

            String tipoDoc = txt.getCampo(1) != null ? txt.getCampo(1).trim() : null;
            if (tipoDoc == null || tipoDoc.isEmpty()){
                mensagens.add("Tipo de documento não informado. Linha: " + linha);
                continue;
            }

            String numDocStr = txt.getCampo(2) != null ? txt.getCampo(2).trim() : null;
            if (numDocStr == null || numDocStr.isEmpty()){
                mensagens.add("Número do documento não informado. Linha: " + linha);
                continue;
            }

            Integer numDoc;
            LocalDate dtEntrega;
            LocalDate dtCambio;
            try {
                numDoc = Integer.parseInt(numDocStr);
                dtEntrega = converterData(txt.getCampo(3));
                dtCambio = converterData(txt.getCampo(4));
            } catch (Exception e) {
                mensagens.add("Valor inválido na linha " + linha + ": " + e.getMessage());
                continue;
            }

            String codMoeda = txt.getCampo(5) != null ? txt.getCampo(5).trim() : null;
            Aag10 aag10 = null;
            if (codMoeda != null && !codMoeda.isEmpty()){
                aag10 = getSession().createCriteria(Aag10.class)
                        .addWhere(Criterions.eq("aag10codigo", codMoeda))
                        .addWhere(getSamWhere().getCritPadrao(Aag10.class))
                        .get(ColumnType.ENTITY);
                if (aag10 == null){
                    mensagens.add("Não foi encontrada moeda com o código " + codMoeda + ". Linha: " + linha);
                    continue;
                }
            }

            if (dtEntrega == null && dtCambio == null && aag10 == null){
                mensagens.add("Nenhuma data ou moeda informada para o documento " + numDoc + " do tipo " + tipoDoc + ". Linha: " + linha);
                continue;
            }

            List<Long> idsDocumentos = buscarIdsDocumentos(tipoDoc, numDoc);
            if (idsDocumentos.size() == 0){
                mensagens.add("Não foi encontrado documento com o número " + numDoc + " e tipo " + tipoDoc + ". Linha: " + linha);
                continue;
            }
            if (idsDocumentos.size() > 1){
                mensagens.add("Foram encontrados " + idsDocumentos.size() + " documentos com o número " + numDoc + " e tipo " + tipoDoc + ", nenhum foi alterado. Linha: " + linha);
                continue;
            }

            Eaa01 eaa01 = getSession().get(Eaa01.class, idsDocumentos.get(0));

            if (dtCambio != null || aag10 != null){
                if (dtCambio != null){
                    TableMap jsonEaa01 = eaa01.eaa01json != null ? eaa01.eaa01json : new TableMap();
                    jsonEaa01.put("data_cambio", dtCambio);
                    eaa01.setEaa01json(jsonEaa01);
                }
                if (aag10 != null) eaa01.setEaa01moeda(aag10);
                getSession().persist(eaa01);
            }

            if (dtEntrega != null){
                List<Eaa0103> itens = getSession().createCriteria(Eaa0103.class)
                        .addWhere(Criterions.eq("eaa0103doc", eaa01.eaa01id))
                        .getList(ColumnType.ENTITY);

                if (itens == null || itens.size() == 0){
                    mensagens.add("O documento " + numDoc + " do tipo " + tipoDoc + " não possui itens para atualizar a data de entrega. Linha: " + linha);
                    continue;
                }

                for (Eaa0103 eaa0103 : itens){
                    eaa0103.setEaa0103dtEntrega(dtEntrega);
                    getSession().persist(eaa0103);
                }
            }
        }

        if(mensagens.size() > 0){
            gravarInconsistenciasRepositorio(mensagens);
        }
    }

    private List<Long> buscarIdsDocumentos(String tipoDoc, Integer numDoc){
        return getSession().createQuery("SELECT eaa01id FROM Eaa01 " +
                " INNER JOIN Abb01 ON abb01id = eaa01central " +
                " INNER JOIN Aah01 ON aah01id = abb01tipo " +
                " WHERE aah01codigo = :tipoDoc AND abb01num = :numDoc " +
                getSamWhere().getWherePadrao("AND", Eaa01.class))
                .setParameter("tipoDoc", tipoDoc)
                .setParameter("numDoc", numDoc)
                .getList(ColumnType.LONG);
    }

    private LocalDate converterData(String valor){
        if(valor == null || valor.trim().isEmpty()) return null;
        String v = valor.trim();
        if(v.contains("/")) return LocalDate.parse(v, DateTimeFormatter.ofPattern("dd/MM/yyyy"));
        if(v.length() == 8 && !v.contains("-")) return LocalDate.parse(v, DateTimeFormatter.ofPattern("yyyyMMdd"));
        return LocalDate.parse(v.substring(0, 10)); // yyyy-MM-dd
    }

    private gravarInconsistenciasRepositorio(List<String> mensagens){
        Aba20 aba20 = session.createCriteria(Aba20.class).addWhere(Criterions.eq("aba20codigo", "Avisos")).get(ColumnType.ENTITY);

        if(aba20 == null) throw new ValidacaoException("Repositório de dados 'Avisos' não encontrado.")

        for(String mensagem : mensagens){
            Aba2001 aba2001 = new Aba2001();
            aba2001.setAba2001rd(aba20)
            aba2001.setAba2001lcto(mensagens.indexOf(mensagem))
            aba2001.setAba2001prop("Aviso")
            TableMap json = new TableMap()
            json.put("msg", mensagem)
            aba2001.setAba2001json(json);

            session.persist(aba2001)
        }
    }
}
