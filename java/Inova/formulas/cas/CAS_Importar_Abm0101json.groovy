package Inova.formulas.cas

import br.com.multitec.utils.ValidacaoException
import br.com.multitec.utils.collections.TableMap
import sam.model.entities.ab.Aba20
import sam.model.entities.ab.Aba2001
import sam.model.entities.ab.Abe01
import org.apache.poi.xssf.usermodel.XSSFSheet
import sam.model.entities.aa.Aac01
import sam.model.entities.ab.Abm0101
import org.apache.commons.io.FileUtils
import org.springframework.web.multipart.MultipartFile
import br.com.multiorm.ColumnType
import br.com.multiorm.criteria.criterion.Criterions
import br.com.multitec.utils.TextFileLeitura
import sam.dicdados.FormulaTipo
import sam.server.samdev.formula.FormulaBase
import java.time.LocalDate

public class CAS_Importar_Abm0101json extends FormulaBase{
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
            Long idItem = Long.parseLong(txt.getCampo(1))
            Abm0101 abm0101 = getSession().get(Abm0101.class, Criterions.eq("abm0101item", idItem))
            if (abm0101 == null ){
                mensagens.add("Não foi encontrado tabela Abm0101 para o item " + idItem + ". Linha: " + linha);
                continue;
            }

            TableMap jsonAbm0101 = abm0101.abm0101json != null ? abm0101.abm0101json : new TableMap();

            jsonAbm0101.put("aliq_ir", converterBigDecimal(txt.getCampo(2)));
            jsonAbm0101.put("aliq_iss", converterBigDecimal(txt.getCampo(3)));
            jsonAbm0101.put("aliq_carga_trib_nac", converterBigDecimal(txt.getCampo(4)));
            jsonAbm0101.put("aliq_carga_trib_imp", converterBigDecimal(txt.getCampo(5)));
            jsonAbm0101.put("aliq_csll", converterBigDecimal(txt.getCampo(6)));
            jsonAbm0101.put("preco_presumido_antigo", converterBigDecimal(txt.getCampo(7)));
            jsonAbm0101.put("medida_trib", converterBigDecimal(txt.getCampo(8)));
            jsonAbm0101.put("ultimo_importacao", converterBigDecimal(txt.getCampo(9)));
            jsonAbm0101.put("preco_max_real", converterBigDecimal(txt.getCampo(10)));
            jsonAbm0101.put("aliq_importacao", converterBigDecimal(txt.getCampo(11)));
            jsonAbm0101.put("aliq_pis", converterBigDecimal(txt.getCampo(12)));
            jsonAbm0101.put("aliq_cofins", converterBigDecimal(txt.getCampo(13)));
            jsonAbm0101.put("aliq_red_bc_icms", converterBigDecimal(txt.getCampo(14)));
            jsonAbm0101.put("aliq_icms", converterBigDecimal(txt.getCampo(15)));
            jsonAbm0101.put("preco_max_dolar", converterBigDecimal(txt.getCampo(16)));
            jsonAbm0101.put("aliq_fixa_icms_sub", converterBigDecimal(txt.getCampo(17)));
            jsonAbm0101.put("q_venda_q_conv", converterBigDecimal(txt.getCampo(18)));
            jsonAbm0101.put("preco_medio_anterior", converterBigDecimal(txt.getCampo(19)));
            jsonAbm0101.put("preco_medio_atual", converterBigDecimal(txt.getCampo(20)));
            jsonAbm0101.put("preco_diverso_custo", converterBigDecimal(txt.getCampo(21)));
            jsonAbm0101.put("preco_diverso_maior", converterBigDecimal(txt.getCampo(22)));
            jsonAbm0101.put("preco_diverso_menor", converterBigDecimal(txt.getCampo(23)));
            jsonAbm0101.put("preco_diverso_ultimo", converterBigDecimal(txt.getCampo(24)));
            jsonAbm0101.put("lote_min", converterBigDecimal(txt.getCampo(25)));
            jsonAbm0101.put("estoque_max", converterBigDecimal(txt.getCampo(26)));
            jsonAbm0101.put("estoque_min", converterBigDecimal(txt.getCampo(27)));
            jsonAbm0101.put("custo_presumido", converterBigDecimal(txt.getCampo(28)));
            jsonAbm0101.put("versao", txt.getCampo(29) != null ? txt.getCampo(29).replace('"', "") : null);

            abm0101.setAbm0101json(jsonAbm0101)
            getSession().persist(abm0101);

        }

        if(mensagens.size() > 0){
            gravarInconsistenciasRepositorio(mensagens);
        }
    }
    private BigDecimal converterBigDecimal(String valor){
        if(valor == null || valor.trim().isEmpty()) return BigDecimal.ZERO;
        return new BigDecimal(valor.trim());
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