package Inova.formulas.cas

import br.com.multitec.utils.ValidacaoException
import br.com.multitec.utils.collections.TableMap
import sam.model.entities.ab.Aba20
import sam.model.entities.ab.Aba2001
import sam.model.entities.ab.Abe01
import sam.model.entities.ab.Abm10
import sam.model.entities.ab.Abm1003
import org.apache.commons.io.FileUtils
import org.springframework.web.multipart.MultipartFile
import br.com.multiorm.ColumnType
import br.com.multiorm.criteria.criterion.Criterions
import br.com.multitec.utils.TextFileLeitura
import sam.dicdados.FormulaTipo
import sam.server.samdev.formula.FormulaBase

public class CAS_Importar_Abm1003 extends FormulaBase{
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

            String codigoAbm10 = txt.getCampo(1) != null ? txt.getCampo(1).trim() : null;
            if (codigoAbm10 == null || codigoAbm10.isEmpty()){
                mensagens.add("Código da tabela Abm10 não informado. Linha: " + linha);
                continue;
            }

            Abm10 abm10 = getSession().get(Abm10.class, Criterions.eq("abm10codigo", codigoAbm10))
            if (abm10 == null){
                mensagens.add("Não foi encontrado tabela Abm10 com o código " + codigoAbm10 + ". Linha: " + linha);
                continue;
            }

            String idEntidadeStr = txt.getCampo(2) != null ? txt.getCampo(2).trim() : null;
            if (idEntidadeStr == null || idEntidadeStr.isEmpty()){
                mensagens.add("ID da entidade não informado. Linha: " + linha);
                continue;
            }

            Long idEntidade = Long.parseLong(idEntidadeStr)
            Abe01 abe01 = getSession().get(Abe01.class, idEntidade)
            if (abe01 == null){
                mensagens.add("Não foi encontrada entidade com o ID " + idEntidade + ". Linha: " + linha);
                continue;
            }

            Abm1003 abm1003 = getSession().get(Abm1003.class, Criterions.where("abm1003cv = " + abm10.abm10id + " AND abm1003ent = " + abe01.abe01id))
            if (abm1003 == null){
                abm1003 = new Abm1003();
                abm1003.setAbm1003cv(abm10);
                abm1003.setAbm1003ent(abe01);
            }

            TableMap jsonAbm1003 = abm1003.abm1003json != null ? abm1003.abm1003json : new TableMap();

            jsonAbm1003.put("aliq_icms", converterBigDecimal(txt.getCampo(3)));
            jsonAbm1003.put("aliq_ipi", converterBigDecimal(txt.getCampo(4)));

            abm1003.setAbm1003json(jsonAbm1003)
            getSession().persist(abm1003);
        }

        if(mensagens.size() > 0){
            gravarInconsistenciasRepositorio(mensagens);
        }
    }
    private BigDecimal converterBigDecimal(String valor){
        if(valor == null || valor.trim().isEmpty()) return BigDecimal.ZERO;
        return new BigDecimal(valor.trim().replace(",", "."));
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
