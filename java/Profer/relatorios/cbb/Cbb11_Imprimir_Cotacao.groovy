package Profer.relatorios.cbb

import br.com.multiorm.criteria.criterion.Criterions
import br.com.multitec.utils.Email
import br.com.multitec.utils.ValidacaoException
import br.com.multitec.utils.collections.TableMap
import sam.model.entities.aa.Aab10
import sam.model.entities.aa.Aab1008
import sam.server.cas.service.CAS1010Service
import sam.server.samdev.relatorio.DadosParaDownload
import sam.server.samdev.relatorio.RelatorioBase
import sam.server.samdev.utils.Parametro

import javax.mail.util.ByteArrayDataSource
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import net.sf.jasperreports.engine.JasperPrint
import net.sf.jasperreports.engine.JasperReport

public class Cbb11_Imprimir_Cotacao extends RelatorioBase {

    private static final String NOME_RELATORIO = "Cbb_Impressao_Cotacao"
    private static final DateTimeFormatter FORMATO_DATA = DateTimeFormatter.ofPattern("dd/MM/yyyy")

    @Override
    public String getNomeTarefa() {
        return "Cbb - Imprimir Cotação"
    }

    @Override
    public Map<String, Object> criarValoresIniciais() {
        Map<String, Object> filtrosDefault = new HashMap<>()
        return filtrosDefault
    }

    @Override
    public DadosParaDownload executar() {
        List<Long> cbb11s = getListLong("cbb11s")
        if (cbb11s == null || cbb11s.isEmpty()) interromper("Nenhuma cotação foi selecionada para impressão.")

        List<TableMap> cotacoes = buscarCotacoes(cbb11s)
        if (cotacoes == null || cotacoes.isEmpty()) interromper("Não foram encontradas cotações para os registros selecionados.")

        // Itens buscados à parte (uma consulta só) e agrupados por cotação, para continuar enviando 1 e-mail por cotação
        Map<Long, List<TableMap>> itensPorCotacao = buscarItens(cbb11s)
        validarItens(cotacoes, itensPorCotacao)

        String empresa = obterEmpresaAtiva()?.aac10rs

        List<String> erros = enviarCotacoesEmail(cotacoes, itensPorCotacao, empresa)
        if (!erros.isEmpty()) {
            interromper("Ocorreram falhas no envio de " + erros.size() + " de " + cotacoes.size() + " cotação(ões):\n" + erros.join("\n"))
        }

        try {
            return gerarPDF(NOME_RELATORIO, montarDadosRelatorio(cotacoes, itensPorCotacao, empresa))
        } catch (ValidacaoException e) {
            throw e
        } catch (Exception e) {
            interromper("Os e-mails foram enviados, mas ocorreu um erro ao gerar o PDF da cotação: " + obterMensagemErro(e))
        }
        return null
    }

    // ---------------------------------------------------------------- Consultas

    private List<TableMap> buscarCotacoes(List<Long> cbb11s) {
        // E-mail do destinatário: usa o próprio contato quando ele já for um e-mail; senão busca o e-mail
        // do contato da entidade com o mesmo nome; por último, o primeiro contato da entidade com e-mail.
        String sql = " SELECT cbb11id, cbb10num AS numCotacao, cbb10descr AS descrCotacao, " +
                     "        cbb10data AS dataCotacao, cbb10vcto AS vctoCotacao, cbb11contato AS contato, " +
                     "        abe01codigo AS codFornecedor, abe01na AS nomeFornecedor, " +
                     "        COALESCE( " +
                     "            CASE WHEN cbb11contato LIKE '%@%' THEN TRIM(cbb11contato) END, " +
                     "            (SELECT TRIM(abe0104email) FROM abe0104 " +
                     "              WHERE abe0104ent = cbb11ent " +
                     "                AND UPPER(TRIM(abe0104nome)) = UPPER(TRIM(cbb11contato)) " +
                     "                AND TRIM(COALESCE(abe0104email, '')) <> '' " +
                     "              ORDER BY abe0104id LIMIT 1), " +
                     "            (SELECT TRIM(abe0104email) FROM abe0104 " +
                     "              WHERE abe0104ent = cbb11ent " +
                     "                AND TRIM(COALESCE(abe0104email, '')) <> '' " +
                     "              ORDER BY abe0104id LIMIT 1) " +
                     "        ) AS emailDestino " +
                     " FROM cbb11 " +
                     " INNER JOIN cbb10 ON cbb10id = cbb11precot " +
                     " LEFT JOIN abe01 ON abe01id = cbb11ent " +
                     " WHERE cbb11id IN (:cbb11s) " +
                     " ORDER BY cbb10num, abe01codigo"

        try {
            return getAcessoAoBanco().buscarListaDeTableMap(sql, Parametro.criar("cbb11s", cbb11s))
        } catch (Exception e) {
            interromper("Erro ao buscar os dados das cotações: " + obterMensagemErro(e))
        }
        return null
    }

    private Map<Long, List<TableMap>> buscarItens(List<Long> cbb11s) {
        String sql = " SELECT cbb1101cot AS cbb11id, cbb1101id, abm01codigo AS codItem, abm01na AS descrItem, " +
                     "        aam06codigo AS unidade, cbb1101qtc AS quantidade, cbb1101dtentrega AS dtEntrega, " +
                     "        cbb1101obs AS obsItem " +
                     " FROM cbb1101 " +
                     " INNER JOIN abm01 ON abm01id = cbb1101item " +
                     " LEFT JOIN aam06 ON aam06id = cbb1101umc " +
                     " WHERE cbb1101cot IN (:cbb11s) " +
                     " ORDER BY cbb1101cot, cbb1101id"

        List<TableMap> itens
        try {
            itens = getAcessoAoBanco().buscarListaDeTableMap(sql, Parametro.criar("cbb11s", cbb11s))
        } catch (Exception e) {
            interromper("Erro ao buscar os itens das cotações: " + obterMensagemErro(e))
        }

        Map<Long, List<TableMap>> itensPorCotacao = new HashMap<>()
        for (item in itens) {
            itensPorCotacao.computeIfAbsent(item.getLong("cbb11id"), { k -> new ArrayList<TableMap>() }).add(item)
        }
        return itensPorCotacao
    }

    private void validarItens(List<TableMap> cotacoes, Map<Long, List<TableMap>> itensPorCotacao) {
        List<String> semItens = new ArrayList<>()
        for (cotacao in cotacoes) {
            List<TableMap> itens = itensPorCotacao.get(cotacao.getLong("cbb11id"))
            if (itens == null || itens.isEmpty()) {
                semItens.add("- Cotação " + cotacao.getLong("numCotacao") + " (" + (cotacao.getString("nomeFornecedor") ?: "fornecedor não informado") + ")")
            }
        }
        if (!semItens.isEmpty()) {
            interromper("As cotações abaixo não possuem itens:\n" + semItens.join("\n"))
        }
    }

    // ---------------------------------------------------------------- Dados do relatório

    /**
     * Uma linha por item, com os dados da cotação repetidos (o layout agrupa por cbb11id).
     * Datas e quantidades já vão formatadas como texto.
     */
    private List<TableMap> montarDadosRelatorio(List<TableMap> cotacoes, Map<Long, List<TableMap>> itensPorCotacao, String empresa) {
        List<TableMap> linhas = new ArrayList<>()
        for (cotacao in cotacoes) {
            List<TableMap> itens = itensPorCotacao.get(cotacao.getLong("cbb11id")) ?: []
            int seq = 1
            for (item in itens) {
                TableMap linha = new TableMap()
                cotacao.each { k, v -> linha.put(k, v) }
                item.each { k, v -> linha.put(k, v) }

                String codFornecedor = cotacao.getString("codFornecedor")
                String nomeFornecedor = cotacao.getString("nomeFornecedor")

                linha.put("empresa", empresa)
                linha.put("seq", seq++)
                linha.put("numCotacaoStr", cotacao.getLong("numCotacao")?.toString())
                linha.put("fornecedor", [codFornecedor, nomeFornecedor].findAll { it }.join(" - "))
                linha.put("dataCotacaoStr", formatarData(cotacao.getDate("dataCotacao")))
                linha.put("vctoCotacaoStr", formatarData(cotacao.getDate("vctoCotacao")))
                linha.put("quantidadeStr", formatarQuantidade(item.getBigDecimal("quantidade")))
                linha.put("dtEntregaStr", formatarData(item.getDate("dtEntrega")))
                linhas.add(linha)
            }
        }
        return linhas
    }

    // ---------------------------------------------------------------- E-mail

    /**
     * Valida tudo antes de enviar (para não enviar parte dos e-mails e parar no meio por falta de cadastro)
     * e depois envia um e-mail por cotação, cada um com o PDF apenas da sua cotação.
     * Retorna a lista de erros de envio (vazia quando todos foram enviados).
     */
    private List<String> enviarCotacoesEmail(List<TableMap> cotacoes, Map<Long, List<TableMap>> itensPorCotacao, String empresa) {
        Aab1008 aab1008 = buscarEmailUsuarioLogado()
        validarDestinatarios(cotacoes)

        JasperReport report
        try {
            report = carregarArquivoRelatorio(NOME_RELATORIO)
        } catch (Exception e) {
            interromper("Erro ao carregar o layout do relatório '" + NOME_RELATORIO + "': " + obterMensagemErro(e))
        }

        CAS1010Service cas1010Service = aab1008.aab1008assinatura != null ? instanciarService(CAS1010Service.class) : null

        List<String> erros = new ArrayList<>()
        for (cotacao in cotacoes) {
            Long numCotacao = cotacao.getLong("numCotacao")
            String emailDestino = cotacao.getString("emailDestino")
            try {
                List<TableMap> itens = itensPorCotacao.get(cotacao.getLong("cbb11id"))
                List<TableMap> dadosPdf = montarDadosRelatorio([cotacao], itensPorCotacao, empresa)
                enviarEmail(aab1008, cas1010Service, report, cotacao, itens, dadosPdf, empresa)
            } catch (Exception e) {
                erros.add("- Cotação " + numCotacao + " (" + emailDestino + "): " + obterMensagemErro(e))
            }
        }
        return erros
    }

    private Aab1008 buscarEmailUsuarioLogado() {
        Aab10 aab10 = obterUsuarioLogado()
        if (aab10 == null) interromper("Não foi possível identificar o usuário logado.")

        Aab1008 aab1008
        try {
            aab1008 = getSession().createCriteria(Aab1008.class)
                    .addWhere(Criterions.eq("aab1008user", aab10.aab10id))
                    .get()
        } catch (Exception e) {
            interromper("Erro ao buscar a configuração de e-mail do usuário logado: " + obterMensagemErro(e))
        }

        if (aab1008 == null) interromper("O usuário logado não possui configuração de e-mail cadastrada.")
        if (aab1008.aab1008email == null || aab1008.aab1008email.trim().isEmpty()) interromper("Não foi encontrado um e-mail para o usuário logado.")

        return aab1008
    }

    private void validarDestinatarios(List<TableMap> cotacoes) {
        List<String> semEmail = new ArrayList<>()
        for (cotacao in cotacoes) {
            String emailDestino = cotacao.getString("emailDestino")
            if (emailDestino == null || emailDestino.trim().isEmpty()) {
                String fornecedor = cotacao.getString("nomeFornecedor") ?: "fornecedor não informado"
                semEmail.add("- Cotação " + cotacao.getLong("numCotacao") + " (" + fornecedor + ")")
            }
        }
        if (!semEmail.isEmpty()) {
            interromper("Não foi encontrado e-mail do destinatário nas cotações abaixo. Informe o e-mail no contato da cotação ou no cadastro de contatos do fornecedor:\n" + semEmail.join("\n"))
        }
    }

    private void enviarEmail(Aab1008 aab1008, CAS1010Service cas1010Service, JasperReport report, TableMap cotacao,
                             List<TableMap> itens, List<TableMap> dadosPdf, String empresa) {
        Long numCotacao = cotacao.getLong("numCotacao")
        String emailDestino = cotacao.getString("emailDestino").trim()

        // PDF somente com a cotação deste fornecedor
        JasperPrint print = processarRelatorio(report, dadosPdf)
        byte[] bytes = convertPrintToPDF(print)
        ByteArrayDataSource arquivoPdf = new ByteArrayDataSource(bytes, "application/pdf")
        String nomeArquivoPdf = "Cotação Nº " + numCotacao + ".pdf"

        Email email = new Email(aab1008)
        email.assunto = "Solicitação de Cotação Nº " + numCotacao
        email.anexar(arquivoPdf, nomeArquivoPdf, nomeArquivoPdf)
        email.corpoMsg = montarCorpoEmail(cotacao, itens, empresa)
        email.setEmailDestinoPara(emailDestino)

        if (cas1010Service != null) {
            email.adicionarAssinatura(cas1010Service.converterAssinaturaDoEmailEmInputStream(aab1008.aab1008assinatura))
        }

        email.enviar()
    }

    private String montarCorpoEmail(TableMap cotacao, List<TableMap> itens, String empresaRs) {
        String numCotacao = escaparHtml(cotacao.getLong("numCotacao")?.toString())
        String empresa = escaparHtml(empresaRs)

        return "<html><body style=\"margin:0;padding:0;background-color:#f4f6f8;\">" +
               "<table width=\"100%\" cellpadding=\"0\" cellspacing=\"0\" style=\"background-color:#f4f6f8;padding:24px 0;\"><tr><td align=\"center\">" +
               "<table width=\"640\" cellpadding=\"0\" cellspacing=\"0\" style=\"background-color:#ffffff;border:1px solid #dde3ea;border-radius:6px;font-family:Arial,Helvetica,sans-serif;color:#333333;\">" +

               // Cabeçalho
               "<tr><td style=\"background-color:#1f4e79;padding:20px 28px;border-radius:6px 6px 0 0;\">" +
               "<h2 style=\"margin:0;font-size:20px;color:#ffffff;\">Solicitação de Cotação</h2>" +
               (empresa ? "<p style=\"margin:4px 0 0 0;font-size:13px;color:#d6e4f0;\">" + empresa + "</p>" : "") +
               "</td></tr>" +

               // Corpo
               "<tr><td style=\"padding:28px;font-size:14px;line-height:1.6;\">" +
               "<p style=\"margin:0 0 16px 0;\">Prezado Fornecedor(a),</p>" +
               "<p style=\"margin:0 0 16px 0;\">Solicitamos, por gentileza, que analise a cotação em anexo e nos encaminhe seu orçamento para os itens abaixo:</p>" +
               montarTabelaItensEmail(itens) +
               "<p style=\"margin:0 0 16px 0;\">O arquivo <b>Cotação Nº " + numCotacao + ".pdf</b> segue anexo a este e-mail.</p>" +
               "<p style=\"margin:0 0 4px 0;\">Aguardamos seu retorno.</p>" +
               "<p style=\"margin:16px 0 0 0;\">Atenciosamente,</p>" +
               (empresa ? "<p style=\"margin:0;font-weight:bold;\">" + empresa + "</p>" : "") +
               "</td></tr>" +

               // Rodapé
               "<tr><td style=\"background-color:#f4f6f8;padding:14px 28px;border-top:1px solid #dde3ea;border-radius:0 0 6px 6px;font-size:11px;color:#888888;text-align:center;\">" +
               "E-mail enviado automaticamente pelo sistema. Em caso de dúvidas, responda a este e-mail." +
               "</td></tr>" +

               "</table>" +
               "</td></tr></table>" +
               "</body></html>"
    }

    private String montarTabelaItensEmail(List<TableMap> itens) {
        String th = "padding:8px;background-color:#1f4e79;color:#ffffff;font-size:12px;border:1px solid #1f4e79;"
        StringBuilder html = new StringBuilder()
        html.append("<table width=\"100%\" cellpadding=\"0\" cellspacing=\"0\" style=\"border-collapse:collapse;font-size:12px;margin:0 0 20px 0;\">")
        html.append("<tr>")
        html.append("<th style=\"" + th + "text-align:center;\">Item</th>")
        html.append("<th style=\"" + th + "text-align:left;\">Código</th>")
        html.append("<th style=\"" + th + "text-align:left;\">Descrição</th>")
        html.append("<th style=\"" + th + "text-align:center;\">UN</th>")
        html.append("<th style=\"" + th + "text-align:right;\">Quantidade</th>")
        html.append("<th style=\"" + th + "text-align:center;\">Entrega</th>")
        html.append("</tr>")

        int seq = 1
        for (item in itens) {
            String fundo = seq % 2 == 0 ? "#f4f6f8" : "#ffffff"
            String td = "padding:6px 8px;border:1px solid #dde3ea;background-color:" + fundo + ";"
            String obs = escaparHtml(item.getString("obsItem"))
            String descricao = escaparHtml(item.getString("descrItem")) ?: ""
            if (obs) descricao += "<br><span style=\"font-size:11px;color:#777777;\">Obs.: " + obs + "</span>"

            html.append("<tr>")
            html.append("<td style=\"" + td + "text-align:center;\">" + seq + "</td>")
            html.append("<td style=\"" + td + "\">" + (escaparHtml(item.getString("codItem")) ?: "") + "</td>")
            html.append("<td style=\"" + td + "\">" + descricao + "</td>")
            html.append("<td style=\"" + td + "text-align:center;\">" + (escaparHtml(item.getString("unidade")) ?: "") + "</td>")
            html.append("<td style=\"" + td + "text-align:right;\">" + (formatarQuantidade(item.getBigDecimal("quantidade")) ?: "") + "</td>")
            html.append("<td style=\"" + td + "text-align:center;\">" + (formatarData(item.getDate("dtEntrega")) ?: "-") + "</td>")
            html.append("</tr>")
            seq++
        }
        html.append("</table>")
        return html.toString()
    }

    // ---------------------------------------------------------------- Utilitários

    private String formatarData(LocalDate data) {
        return data != null ? data.format(FORMATO_DATA) : null
    }

    private String formatarQuantidade(BigDecimal valor) {
        if (valor == null) return null
        DecimalFormat formato = new DecimalFormat("#,##0.####", new DecimalFormatSymbols(new Locale("pt", "BR")))
        return formato.format(valor)
    }

    private String escaparHtml(String texto) {
        if (texto == null) return null
        return texto.trim()
                .replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;")
                .replace("\"", "&quot;")
                .replace("'", "&#39;")
    }

    private String obterMensagemErro(Throwable e) {
        Throwable causa = e
        while (causa.getCause() != null && causa.getCause() != causa) causa = causa.getCause()
        String msg = causa.getMessage()
        return msg != null && !msg.trim().isEmpty() ? msg : causa.getClass().getSimpleName()
    }
}
