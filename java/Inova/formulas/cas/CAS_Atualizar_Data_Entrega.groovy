package Inova.formulas.cas

import br.com.multitec.utils.ValidacaoException
import br.com.multitec.utils.collections.TableMap
import sam.model.entities.ab.Aba20
import sam.model.entities.ab.Aba2001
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
 * Atualiza a data de entrega dos itens (eaa0103dtEntrega) de documentos.
 * Layout do arquivo (separado por pipe): Tipo Doc|Numero|Data Entrega
 * A primeira linha é ignorada quando for cabeçalho (número não numérico).
 * O documento (Eaa01) é localizado pelo código do tipo de documento (aah01codigo) e pelo número (abb01num).
 * Datas aceitas: dd/MM/yyyy, yyyy-MM-dd ou yyyyMMdd.
 */
public class CAS_Atualizar_Data_Entrega extends FormulaBase{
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

        int linha = 0;
        while (txt.nextLine()){
            linha++

            // Ignora o cabeçalho (Tipo Doc|Numero|Data Entrega)
            if (linha == 1 && txt.getCampo(2) != null && !txt.getCampo(2).trim().isNumber()) continue;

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
            try {
                numDoc = Integer.parseInt(numDocStr);
                dtEntrega = converterData(txt.getCampo(3));
            } catch (Exception e) {
                mensagens.add("Valor inválido na linha " + linha + ": " + e.getMessage());
                continue;
            }

            if (dtEntrega == null){
                mensagens.add("Data de entrega não informada para o documento " + numDoc + " do tipo " + tipoDoc + ". Linha: " + linha);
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

            List<Eaa0103> itens = getSession().createCriteria(Eaa0103.class)
                    .addWhere(Criterions.eq("eaa0103doc", idsDocumentos.get(0)))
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
