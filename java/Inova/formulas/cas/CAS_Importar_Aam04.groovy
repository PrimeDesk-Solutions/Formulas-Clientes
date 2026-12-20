package Inova.formulas.cas

import br.com.multitec.utils.ValidacaoException
import br.com.multitec.utils.collections.TableMap
import sam.model.entities.ab.Aba20
import sam.model.entities.ab.Aba2001
import sam.model.entities.aa.Aam04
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
 * Importa status de estoque (Aam04).
 * Layout do arquivo (separado por pipe): ID|CODIGO|DISPONIVEL|DI
 * Procura o registro pelo id (campo 1): se existir atualiza, senão cadastra com o mesmo id.
 */
public class CAS_Importar_Aam04 extends FormulaBase{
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

            String idStr = txt.getCampo(1) != null ? txt.getCampo(1).trim() : null;
            if (idStr == null || idStr.isEmpty()){
                mensagens.add("ID do status não informado. Linha: " + linha);
                continue;
            }

            String codigo = txt.getCampo(2) != null ? txt.getCampo(2).trim() : null;
            if (codigo == null || codigo.isEmpty()){
                mensagens.add("Código do status não informado. Linha: " + linha);
                continue;
            }

            Long id;
            Integer disp;
            LocalDate di;
            try {
                id = Long.parseLong(idStr);
                disp = converterInteger(txt.getCampo(3));
                di = converterData(txt.getCampo(4));
            } catch (Exception e) {
                mensagens.add("Valor inválido na linha " + linha + ": " + e.getMessage());
                continue;
            }

            Aam04 aam04 = getSession().get(Aam04.class, id);
            if (aam04 != null){
                aam04.setAam04codigo(codigo);
                aam04.setAam04disp(disp);
                aam04.setAam04di(di);
                getSession().persist(aam04);
            }else{
                // Cadastra mantendo o id do arquivo (o persist geraria um novo id pela sequência)
                String sql = "INSERT INTO aam04 (aam04id, aam04codigo, aam04disp, aam04di) VALUES (:id, :codigo, :disp, :di)";
                getSession().createQuery(sql)
                        .setParameter("id", id)
                        .setParameter("codigo", codigo)
                        .setParameter("disp", disp)
                        .setParameter("di", di)
                        .executeUpdate();
            }
        }

        if(mensagens.size() > 0){
            gravarInconsistenciasRepositorio(mensagens);
        }
    }

    private Integer converterInteger(String valor){
        if(valor == null || valor.trim().isEmpty()) return 0;
        String v = valor.trim().toUpperCase();
        if(v == "S" || v == "SIM" || v == "TRUE") return 1;
        if(v == "N" || v == "NAO" || v == "NÃO" || v == "FALSE") return 0;
        return Integer.parseInt(v);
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
