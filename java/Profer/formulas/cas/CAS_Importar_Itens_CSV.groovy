package Profer.formulas.cas

import br.com.multiorm.ColumnType
import br.com.multiorm.criteria.criterion.Criterions
import br.com.multitec.utils.ValidacaoException
import br.com.multitec.utils.collections.TableMap
import org.springframework.web.multipart.MultipartFile
import sam.dicdados.FormulaTipo
import sam.model.entities.aa.Aac01
import sam.model.entities.aa.Aac1001
import sam.model.entities.ab.Aba20
import sam.model.entities.ab.Aba2001
import sam.model.entities.ab.Abm01
import sam.server.samdev.formula.FormulaBase

import java.nio.charset.StandardCharsets

/**
 * Importa itens (Abm01) a partir de um arquivo CSV separado por pipe.
 *
 * Layout de cada linha: |CODIGO|DESCRICAO|
 *   Ex.: |MPPRCHA001001|Chapa ASTM A36 0,10mm|
 *
 * - Item existente (mesmo código, tipo Material, mesmo GC da empresa ativa):
 *   atualiza abm01na e abm01descr.
 * - Item inexistente: cria um novo Abm01 com os campos obrigatórios.
 */
public class CAS_Importar_Itens_CSV extends FormulaBase{
    private MultipartFile arquivo;

    // Valores padrão para os campos obrigatórios de um novo item
    private static final Integer TIPO_MATERIAL = 0;   // abm01tipo: 0 - Material
    private static final Integer GRUPO_NAO = 0;       // abm01grupo: 0 - Item (não é grupo)
    private static final Integer ARRED_UMU = 6;       // abm01arredUmu: casas decimais da unidade

    // Tamanhos máximos das colunas no banco
    private static final int TAM_CODIGO = 20;
    private static final int TAM_NA = 40;
    private static final int TAM_DESCR = 120;

    @Override
    public FormulaTipo obterTipoFormula() {
        return FormulaTipo.CAS_IMPORTAR_DADOS;
    }

    @Override
    public void executar() {
        arquivo = get("arquivo");

        if (arquivo == null || arquivo.isEmpty()) throw new ValidacaoException("Nenhum arquivo foi enviado.");

        leituraePersistBanco()
    }

    private void leituraePersistBanco() {
        File file = File.createTempFile(UUID.randomUUID().toString(), "txt");
        arquivo.transferTo(file);

        Aac01 gc = buscarGcItens();
        Map<String, Long> itensExistentes = buscarItensExistentes();
        List<String> mensagens = new ArrayList<>();

        int linha = 0;
        int inseridos = 0;
        int atualizados = 0;

        try {
            // Leitura linha a linha: o arquivo pode ter milhões de registros
            file.withReader(StandardCharsets.UTF_8.name()) { BufferedReader reader ->
                String registro;
                while ((registro = reader.readLine()) != null) {
                    linha++

                    if (linha == 1) registro = removerBOM(registro);
                    if (registro.trim().isEmpty()) continue;

                    String[] campos = separarCampos(registro);
                    if (campos == null) {
                        mensagens.add("Layout inválido (esperado |CODIGO|DESCRICAO|). Linha: " + linha);
                        continue;
                    }

                    String codigo = campos[0];
                    String descricao = campos[1];

                    if (codigo.isEmpty()) {
                        mensagens.add("Código não informado. Linha: " + linha);
                        continue;
                    }
                    if (codigo.length() > TAM_CODIGO) {
                        mensagens.add("Código " + codigo + " maior que " + TAM_CODIGO + " caracteres. Linha: " + linha);
                        continue;
                    }
                    if (descricao.isEmpty()) {
                        mensagens.add("Descrição não informada para o código " + codigo + ". Linha: " + linha);
                        continue;
                    }

                    String na = limitar(descricao, TAM_NA);
                    String descr = limitar(descricao, TAM_DESCR);

                    Long idItem = itensExistentes.get(codigo.toUpperCase());
                    if (idItem != null) {
                        Abm01 abm01 = getSession().get(Abm01.class, idItem);
                        if (abm01 == null) {
                            mensagens.add("Item " + codigo + " não pôde ser carregado. Linha: " + linha);
                            continue;
                        }

                        // Só grava se houve alteração
                        if (na == abm01.getAbm01na() && descr == abm01.getAbm01descr()) continue;

                        abm01.setAbm01na(na);
                        abm01.setAbm01descr(descr);
                        getSession().persist(abm01);
                        atualizados++
                    } else {
                        Abm01 abm01 = new Abm01();
                        abm01.setAbm01tipo(TIPO_MATERIAL);
                        abm01.setAbm01codigo(codigo);
                        abm01.setAbm01grupo(GRUPO_NAO);
                        abm01.setAbm01na(na);
                        abm01.setAbm01descr(descr);
                        abm01.setAbm01arredUmu(ARRED_UMU);
                        abm01.setAbm01gc(gc);

                        getSession().persist(abm01);
                        inseridos++

                        // Evita inserir o mesmo código duas vezes caso o arquivo tenha linhas repetidas
                        if (abm01.getAbm01id() != null) itensExistentes.put(codigo.toUpperCase(), abm01.getAbm01id());
                    }
                }
            }
        } finally {
            file.delete();
        }

        if(mensagens.size() > 0){
            mensagens.add(0, "Importação concluída com inconsistências. Linhas lidas: " + linha + " | Itens inseridos: " + inseridos + " | Itens atualizados: " + atualizados);
            gravarInconsistenciasRepositorio(mensagens);
        }
    }

    /**
     * Separa a linha "|CODIGO|DESCRICAO|" em [codigo, descricao].
     * Aceita também a linha sem os pipes das pontas: "CODIGO|DESCRICAO".
     */
    private String[] separarCampos(String registro) {
        String conteudo = registro.trim();
        if (conteudo.startsWith("|")) conteudo = conteudo.substring(1);
        if (conteudo.endsWith("|")) conteudo = conteudo.substring(0, conteudo.length() - 1);

        int pos = conteudo.indexOf("|");
        if (pos < 0) return null;

        String codigo = conteudo.substring(0, pos).trim();
        String descricao = conteudo.substring(pos + 1).trim().replaceAll("\\s+", " ");
        return [codigo, descricao] as String[];
    }

    private String removerBOM(String texto) {
        if (texto != null && texto.length() > 0 && texto.charAt(0) == '﻿') return texto.substring(1);
        return texto;
    }

    private String limitar(String texto, int tamanho) {
        if (texto == null) return null;
        return texto.length() > tamanho ? texto.substring(0, tamanho).trim() : texto;
    }

    /**
     * Grupo centralizador da tabela Abm01 para a empresa ativa.
     */
    private Aac01 buscarGcItens() {
        Long idGc = getSession().createCriteria(Aac1001.class)
                .addFields("aac1001gc")
                .addWhere(Criterions.eq("aac1001empresa", obterEmpresaAtiva().getAac10id()))
                .addWhere(Criterions.eq("aac1001tabela", "Abm01").ignoreCase(false))
                .get(ColumnType.LONG);

        if (idGc == null) throw new ValidacaoException("Não foi encontrado o grupo centralizador da tabela Abm01 para a empresa ativa.");

        Aac01 aac01 = getSession().get(Aac01.class, idGc);
        if (aac01 == null) throw new ValidacaoException("Grupo centralizador " + idGc + " não encontrado.");

        return aac01;
    }

    /**
     * Carrega uma única vez os itens do tipo Material do GC da empresa ativa: código (maiúsculo) -> id.
     */
    private Map<String, Long> buscarItensExistentes() {
        List<TableMap> itens = getSession().createQuery(
                " SELECT abm01id, abm01codigo FROM Abm01 ",
                " WHERE abm01tipo = :tipo ",
                getSamWhere().getWhereGc("AND", Abm01.class))
                .setParameter("tipo", TIPO_MATERIAL)
                .getListTableMap();

        Map<String, Long> mapa = new HashMap<>();
        for (TableMap item : itens) {
            mapa.put(item.getString("abm01codigo").toUpperCase(), item.getLong("abm01id"));
        }
        return mapa;
    }

    private gravarInconsistenciasRepositorio(List<String> mensagens){
        Aba20 aba20 = session.createCriteria(Aba20.class).addWhere(Criterions.eq("aba20codigo", "Avisos")).get(ColumnType.ENTITY);

        if(aba20 == null) {
            // Sem o repositório não há onde registrar as inconsistências: interrompe exibindo as primeiras
            int limite = Math.min(mensagens.size(), 20);
            String detalhes = String.join("\n", mensagens.subList(0, limite));
            if (mensagens.size() > limite) detalhes += "\n... e mais " + (mensagens.size() - limite) + " mensagem(ns).";
            throw new ValidacaoException("Repositório de dados 'Avisos' não encontrado para registrar as inconsistências:\n" + detalhes);
        }

        int lcto = 0;
        for(String mensagem : mensagens){
            Aba2001 aba2001 = new Aba2001();
            aba2001.setAba2001rd(aba20)
            aba2001.setAba2001lcto(lcto++)
            aba2001.setAba2001prop("Aviso")
            TableMap json = new TableMap()
            json.put("msg", mensagem)
            aba2001.setAba2001json(json);

            session.persist(aba2001)
        }
    }
}
//meta-sis-eyJ0aXBvIjoiZm9ybXVsYSIsImZvcm11bGF0aXBvIjoiMTAwIn0=
