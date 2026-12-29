package PrimeDesk.relatorios.scf;

import java.text.DecimalFormat;
import java.text.Normalizer;
import java.text.NumberFormat;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import javax.mail.util.ByteArrayDataSource;

import br.com.multiorm.criteria.criterion.Criterions;
import br.com.multiorm.criteria.join.Joins;
import br.com.multitec.utils.DateUtils;
import br.com.multitec.utils.Email;
import br.com.multitec.utils.StringUtils;
import br.com.multitec.utils.Utils;
import br.com.multitec.utils.collections.TableMap;
import net.sf.jasperreports.engine.JasperPrint;
import net.sf.jasperreports.engine.JasperReport;
import sam.core.variaveis.MDate;
import sam.model.entities.aa.Aab10;
import sam.model.entities.aa.Aab1008;
import sam.model.entities.aa.Aac10;
import sam.model.entities.ab.Abe0104;
import sam.model.entities.da.Daa01;
import sam.server.cas.service.CAS1010Service;
import sam.server.samdev.relatorio.DadosParaDownload;
import sam.server.samdev.relatorio.RelatorioBase;
import sam.server.samdev.utils.Parametro;

class SCF_Boleto_Itau extends RelatorioBase {
    public final static String PATTERN_DDMMYYYY = "dd/MM/yyyy";

    Integer dacCodigoBarras = 0;

    @Override
    public String getNomeTarefa() {
        return "SCF - Boleto Itaú";
    }

    @Override
    public Map<String, Object> criarValoresIniciais() {
        Map<String, Object> filtrosDefault = new HashMap<>();
        filtrosDefault.put("dataProc", MDate.date());
        filtrosDefault.put("numeroInicial", "000000000");
        filtrosDefault.put("numeroFinal", "999999999");
        filtrosDefault.put("tipoBoleto", "0");
        return Utils.map("filtros", filtrosDefault);
    }

    @Override
    public DadosParaDownload executar() {
        List<TableMap> dados = new ArrayList<>();

        List<Long> idsBancos = getListLong("banco");
        Integer movimento = getInteger("movimento");
        LocalDate dataProc = getLocalDate("dataProc");
        Integer numeroInicial = getInteger("numeroInicial");
        Integer numeroFinal = getInteger("numeroFinal");
        List<Long> entidades = getListLong("entidade");
        LocalDate[] dataVenc = obterPeriodo("dataVenc");
        Long eaa01id = getLong("eaa01id");
        Long daa01id = getLong("daa01id");
        Boolean enviaEmail = getBoolean("enviaEmail");
        List<Long> ids = get("ids"); // Ids vindo da tela da remessa bancaria

        if (dataProc == null) dataProc = LocalDate.now();

        params.put("caminhoLogo", obterCaminhoImagem("scf", "LogoItau.png"));
        params.put("dataProc", dataProc.format(PATTERN_DDMMYYYY));
        params.put("logoBanco", "LOGO_BANCO  |  999-9");
        params.put("localPagamento", "ATÉ O VENCIMENTO, PAGUE EM QUALQUER BANCO OU CORRESPONDENTE NÃO BANCÁRIO. APÓS O VENCIMENTO, ACESSE ITAU.COM.BR/BOLETOS E PAGUE EM QUALQUER BANCO OU CORRESPONDENTE NÃO BANCÁRIO.");

        Aac10 aac10 = getAcessoAoBanco().obterEmpresa(obterEmpresaAtiva().getAac10id());

        List<TableMap> daa01s;

        if (eaa01id != null) { // Impressão SRF1009
            List<Long> daa01ids = buscarIdsDocsSCFPeloIdDocSRF(eaa01id);

            if (daa01ids == null || daa01ids.size() == 0) daa01ids = buscarIdsDocDerivados(eaa01id); // Busca os documentos derivados do transmutado

            if (daa01ids == null || daa01ids.size() == 0) return null;

            daa01s = buscarDadosBoletoPelosIds(daa01ids);
        } else if (daa01id != null) { // Impressão SCF0101
            daa01s = buscarDadosBoletoPelosIds([daa01id]);
        } else if (ids != null && ids.size() > 0) { // Impressão SCF1001
            daa01s = buscarDadosBoletoPelosIds(ids);
        } else { // Impressão Relatório
            daa01s = buscarDadosBoleto(idsBancos, movimento, numeroInicial, numeroFinal, entidades, dataVenc);
        }

        DecimalFormat df = new DecimalFormat("00000000");
        NumberFormat dinheiro = NumberFormat.getCurrencyInstance(new Locale("pt", "BR"));

        for (TableMap daa01 : daa01s) {
            dacCodigoBarras = 0;
            TableMap tm = new TableMap();

            TableMap abf01Json = daa01.getTableMap("abf01json");
            TableMap daa01Json = daa01.getTableMap("daa01json");
            LocalDate dtVctoR = daa01.getDate("daa01dtVctoR");
            if (daa01.getLong("daa01nossoNum") == null) interromper("O documento " + daa01.getInteger("abb01num") + " está sem nosso número, por favor gerar antes de imprimir o boleto.");
            if (daa01.getLong("daa01nossoNum") > 99999999L) interromper("O nosso número do documento " + daa01.getInteger("abb01num") + " tem mais de 8 dígitos.");
            if (!daa01.getString("abf01agencia") || !daa01.getString("abf01conta")) interromper("O cadastro do banco está sem agência ou conta, por favor configurar para a impressão do boleto.");
            String agencia = formatarCampo(daa01.getString("abf01agencia"), 4);
            String conta = formatarCampo(daa01.getString("abf01conta"), 5);
            String nossoNumero = df.format(daa01.getLong("daa01nossoNum"));

            Long fatorVencimento = definirFatorVencimento(dtVctoR);
            String carteira = abf01Json == null ? "" : abf01Json.getString("carteira");
            if (carteira == null || carteira == "") interromper("O cadastro do banco está sem carteira, por favor configurar para a impressão do boleto.");

            tm.put("abe01nome", daa01.getString("abe01nome"));
            tm.put("abe01ni", daa01.getString("abe01ni"));
            tm.put("daa01dtVctoR", dtVctoR);
            tm.put("daa01valor", daa01.getBigDecimal("daa01valor"));
            tm.put("daa01id", daa01.getLong("daa01id"));
            tm.put("carteira", carteira);
            tm.put("tipoBoleto", abf01Json == null ? "" : abf01Json.getString("cod_carteira") == '1' ? 0 : 1);

            if (daa01Json != null && daa01Json.getBigDecimal("multa") != null) {
                tm.put("instrucao1", "Após " + dtVctoR.format(PATTERN_DDMMYYYY) + "  cobrar multa de " + dinheiro.format(daa01Json.getBigDecimal("multa")));
            } else {
                tm.put("instrucao1", "");
            }

            if (daa01Json != null && daa01Json.getBigDecimal("juros") != null) {
                tm.put("instrucao2", "Após " + dtVctoR.format(PATTERN_DDMMYYYY) + "  cobrar " + dinheiro.format(daa01Json.getBigDecimal("juros")) + " por dia de atraso");
            } else {
                tm.put("instrucao2", "");
            }

            if (daa01Json != null && daa01Json.getBigDecimal("desconto") != null && daa01Json.getDate("dt_limite_desc") != null) {
                tm.put("instrucao4", "ATÉ " + daa01Json.getDate("dt_limite_desc").format(PATTERN_DDMMYYYY) + " CONCEDER DESCONTO DE " + dinheiro.format(daa01Json.getBigDecimal("desconto")));
            } else {
                tm.put("instrucao4", "");
            }

            tm.put("abe01id", daa01.getLong("abe01id"));
            tm.put("daa01nossoNum", nossoNumero);
            tm.put("daa01nossonumdv", daa01.getString("daa01nossoNumDV") != null ? daa01.getString("daa01nossoNumDV") : calcularDACNossoNumero(agencia, conta, carteira, nossoNumero));
            tm.put("abb01data", daa01.getDate("abb01data"));
            tm.put("abb01num", daa01.getInteger("abb01num"));
            tm.put("abb01parcela", daa01.getString("abb01parcela"));
            tm.put("aac10rs", aac10.getAac10rs());
            tm.put("aac10ni", aac10.getAac10ni());
            tm.put("abf01agencia", daa01.getString("abf01agencia"));
            tm.put("abf01conta", daa01.getString("abf01conta"));
            tm.put("abf01digconta", daa01.getString("abf01digconta"));
            tm.put("aah01nome", daa01.getString("aah01nome"));
            tm.put("desconto", daa01Json != null ? daa01Json.getBigDecimal_Zero("desconto") : BigDecimal.ZERO);
            tm.put("multa", daa01Json != null ? daa01Json.getBigDecimal_Zero("multa") : BigDecimal.ZERO);

            String codigoBarras = montarCodigoBarras(fatorVencimento, daa01.getBigDecimal("daa01valor"), agencia, conta, nossoNumero, carteira);
            tm.put("codigoBarras", codigoBarras);
            tm.put("codigoLinhaDigitavel", montarLinhaDigitavel(fatorVencimento, daa01.getBigDecimal("daa01valor"), agencia, conta, nossoNumero, carteira));

            TableMap endereco = buscarEndereco(daa01.getLong("abe01id"));
            String enderecoCompleto = "";
            if (endereco != null) {
                enderecoCompleto += endereco.getString("abe0101endereco") == null ? "" : endereco.getString("abe0101endereco") + ", ";
                enderecoCompleto += endereco.getString("abe0101numero") == null ? "" : endereco.getString("abe0101numero") + " ";
                enderecoCompleto += endereco.getString("abe0101bairro") == null ? "" : endereco.getString("abe0101bairro") + " ";
                enderecoCompleto += endereco.getString("aag0201nome") == null ? "" : endereco.getString("aag0201nome") + "/";
                enderecoCompleto += endereco.getString("aag02nome") == null ? "" : endereco.getString("aag02nome") + " ";
            }
            tm.put("endereco", enderecoCompleto);

            dados.add(tm);
        }

//        if (enviaEmail) {
//            if (dados != null && dados.size() > 0) {
//                enviarEmail(numeroInicial, dados);
//            } else {
//                interromper("Não foi encontrado nenhum dado!");
//            }
//        }

        return gerarPDF("SCF_BoletoItau", dados);
    }

    // Período com apenas uma das datas preenchida: completa a outra ponta, para não dar erro nem ignorar o filtro
    private LocalDate[] obterPeriodo(String filtro) {
        LocalDate[] datas = getIntervaloDatas(filtro);
        if (datas == null || (datas[0] == null && datas[1] == null)) return null;
        if (datas[0] == null) datas[0] = LocalDate.of(1900, 1, 1);
        if (datas[1] == null) datas[1] = LocalDate.of(2999, 12, 31);
        return datas;
    }

    // Pasta das imagens do cliente, montada pelo pacote da fórmula (ex.: PrimeDesk.relatorios.scf)
    private String obterCaminhoImagem(String modulo, String arquivo) {
        String cliente = this.getClass().getName().split("\\.")[0];
        return "C:\\SAM-Servidor\\samdev\\resources\\" + cliente + "\\relatorios\\" + modulo + "\\" + arquivo;
    }

    private void enviarEmail(Integer numeroInicial, List<TableMap> dados) {
        JasperReport report = carregarArquivoRelatorio("SCF_BoletoItau");
        JasperPrint print = processarRelatorio(report, dados);

        Long abe01id = dados[0].getLong("abe01id");
        List<Abe0104> emailsDestinos = buscarEmailDestino(abe01id);

        Aab10 aab10 = obterUsuarioLogado();

        Aab1008 aab1008 = getSession().createCriteria(Aab1008.class)
                .addWhere(Criterions.eq("aab1008user", aab10.aab10id))
                .get();

        if (aab1008 == null) interromper("O usuário não possui e-mail cadastrado.");

        if (aab1008.aab1008email == null) interromper("Não foi encontrado um e-mail para o usuário.");

        String corpo = "&nbsp;Prezados<br><br>&nbsp;Segue em anexo o(s) boleto(s) da " + Normalizer.normalize(obterEmpresaAtiva().aac10rs, Normalizer.Form.NFD).replaceAll("[^\\p{ASCII}]", "") +
                " referente a NF " + numeroInicial + ".<br><br>&nbsp;Qualquer duvida entrar em contato.";

        byte[] bytes = convertPrintToPDF(print);
        ByteArrayDataSource arquivoPdf = new ByteArrayDataSource(bytes, "application/pdf");
        String nomeArquivoPdf = "Boleto Num " + numeroInicial + ".pdf";

        if (emailsDestinos == null || emailsDestinos.size() <= 0) interromper("E-mail não encontrado!");

        for (emailDestino in emailsDestinos) {
            if (emailDestino.getAbe0104eMail() != null) {
                Email email = new Email(aab1008);
                email.assunto = "Boleto Referente a NF " + numeroInicial;
                email.anexar(arquivoPdf, nomeArquivoPdf, nomeArquivoPdf);
                email.corpoMsg = corpo;
                email.setEmailDestinoPara(emailDestino.getAbe0104eMail());

                if (aab1008.aab1008assinatura != null) {
                    CAS1010Service cas1010Service = instanciarService(CAS1010Service.class);
                    email.adicionarAssinatura(cas1010Service.converterAssinaturaDoEmailEmInputStream(aab1008.aab1008assinatura));
                }

                email.enviar();
            }
        }
    }

    private List<Abe0104> buscarEmailDestino(Long abe01id) {
        return getSession().createCriteria(Abe0104.class)
                .addJoin(Joins.fetch("abe0104clas"))
                .addJoin(Joins.fetch("abe0104ent"))
                .addWhere(Criterions.eq("aae01codigo", "9002"))
                .addWhere(Criterions.eq("abe01id", abe01id))
                .getList();
    }

    private TableMap buscarEndereco(Long id) {
        String sql = "SELECT abe0101endereco, abe0101numero, abe0101bairro, aag0201nome, aag02nome " +
                "FROM abe0101 " +
                "INNER JOIN abe01 ON abe01id = abe0101ent " +
                "LEFT JOIN aag0201 ON aag0201id = abe0101municipio " +
                "LEFT JOIN aag02 ON aag02id = aag0201uf " +
                "WHERE abe01id = :id AND abe0101principal = 1";

        return getAcessoAoBanco().buscarUnicoTableMap(sql, Parametro.criar("id", id));
    }

    private List<TableMap> buscarDadosBoleto(List<Long> idsBancos, Integer movimento, Integer numeroInicial, Integer numeroFinal, List<Long> entidades, LocalDate[] dataVenc) {
        boolean filtraNumero = numeroInicial != null && numeroFinal != null;
        boolean filtraVencimento = dataVenc != null && dataVenc[0] != null && dataVenc[1] != null;

        String whereBancos = idsBancos != null && idsBancos.size() > 0 ? "AND abf01.abf01id IN (:idsBancos) " : "";
        String whereMovimento = movimento != null ? "AND EXISTS (SELECT 1 FROM daa0102 WHERE daa0102doc = daa01id AND daa0102movim = :idMovimento) " : "";
        String whereNumero = filtraNumero ? "AND abb01.abb01num BETWEEN :numeroInicial AND :numeroFinal " : "";
        String whereVencimento = filtraVencimento ? "AND daa01.daa01dtvctor BETWEEN :dtVencIni AND :dtVencFin " : "";
        String whereEntidade = entidades != null && entidades.size() > 0 ? "AND abe01.abe01id IN (:idsEntidades) " : "";

        Parametro parametroBancos = idsBancos != null && idsBancos.size() > 0 ? Parametro.criar("idsBancos", idsBancos) : null;
        Parametro parametroMovimento = movimento != null ? Parametro.criar("idMovimento", movimento) : null;
        Parametro parametroNumeroInicial = filtraNumero ? Parametro.criar("numeroInicial", numeroInicial) : null;
        Parametro parametroNumeroFinal = filtraNumero ? Parametro.criar("numeroFinal", numeroFinal) : null;
        Parametro parametroDtVencIni = filtraVencimento ? Parametro.criar("dtVencIni", dataVenc[0]) : null;
        Parametro parametroDtVencFin = filtraVencimento ? Parametro.criar("dtVencFin", dataVenc[1]) : null;
        Parametro parametroEntidades = entidades != null && entidades.size() > 0 ? Parametro.criar("idsEntidades", entidades) : null;

        String sql = obterSelectBoleto() +
                getSamWhere().getWherePadrao("WHERE", Daa01.class) + " " +
                "AND daa01.daa01rp = 0 AND daa01.daa01previsao = 0 AND daa01.daa01dtbaixa IS NULL " + // Somente documentos a receber em aberto
                whereBancos +
                whereMovimento +
                whereNumero +
                whereVencimento +
                whereEntidade +
                "ORDER BY abb01.abb01num, abb01.abb01parcela";

        return getAcessoAoBanco().buscarListaDeTableMap(sql, parametroBancos, parametroMovimento, parametroNumeroInicial, parametroNumeroFinal,
                parametroDtVencIni, parametroDtVencFin, parametroEntidades);
    }

    private List<TableMap> buscarDadosBoletoPelosIds(List<Long> daa01ids) {
        String sql = obterSelectBoleto() +
                getSamWhere().getWherePadrao("WHERE", Daa01.class) + " " +
                "AND daa01id IN (:daa01ids) " +
                "ORDER BY abb01.abb01num, abb01.abb01parcela";

        return getAcessoAoBanco().buscarListaDeTableMap(sql, Parametro.criar("daa01ids", daa01ids));
    }

    private String obterSelectBoleto() {
        return "SELECT abe01.abe01codigo, abe01.abe01id, abe01.abe01nome, daa01.daa01json, abe01.abe01ni, daa01.daa01dtvctor, daa01.daa01valor, daa01.daa01id, " +
                "daa01.daa01nossonum, daa01.daa01nossonumdv, abb01.abb01num, abb01.abb01data, abb01.abb01parcela, " +
                "abf01.abf01agencia, abf01.abf01conta, abf01.abf01digconta, abf01.abf01json, abf01.abf01numero, aah01.aah01nome " +
                "FROM daa01 AS daa01 " +
                "INNER JOIN abb01 AS abb01 ON abb01id = daa01central " +
                "INNER JOIN abe01 AS abe01 ON abe01id = abb01ent " +
                "INNER JOIN abf01 AS abf01 ON abf01id = daa01banco " +
                "LEFT JOIN aah01 ON aah01id = abb01tipo ";
    }

    private List<Long> buscarIdsDocsSCFPeloIdDocSRF(Long eaa01id) {
        String sql = "SELECT DISTINCT daa01id " +
                "FROM daa01 " +
                "INNER JOIN abb01 AS central ON central.abb01id = daa01central " +
                "INNER JOIN abb0102 ON abb0102doc = central.abb01id " +
                "INNER JOIN abb01 AS centralsrf ON centralsrf.abb01id = abb0102central " +
                "INNER JOIN eaa01 ON eaa01central = centralsrf.abb01id " +
                "INNER JOIN eaa0113 ON eaa0113doc = eaa01id " +
                "WHERE eaa01id = :eaa01id " +
                "AND central.abb01quita = 0 " +
                "AND daa01cashback2 IS NULL " +
                "AND daa01rp = 0 " +
                "AND daa01previsao = 0 " +
                "AND daa01banco IS NOT NULL";

        return getAcessoAoBanco().obterListaDeLong(sql, Parametro.criar("eaa01id", eaa01id));
    }

    private List<Long> buscarIdsDocDerivados(Long eaa01id) {
        // Documento transmutado
        String sql = "SELECT abb01id " +
                "FROM daa01 " +
                "INNER JOIN abb0102 ON daa01central = abb0102doc " +
                "INNER JOIN abb01 ON daa01central = abb01id " +
                getSamWhere().getWherePadrao("WHERE", Daa01.class) + " " +
                "AND abb0102central = (SELECT eaa01central FROM eaa01 WHERE eaa01id = :eaa01id) " +
                "AND daa01rp = 0 AND daa01previsao = 0 " +
                "AND abb01status = 2";

        List<Long> idsDocsOrigem = getAcessoAoBanco().obterListaDeLong(sql, Parametro.criar("eaa01id", eaa01id));

        if (idsDocsOrigem == null || idsDocsOrigem.size() == 0) return null;

        String sqlDerivados = "SELECT DISTINCT daa01id " +
                "FROM daa01 " +
                "INNER JOIN abb0102 ON daa01central = abb0102doc " +
                "INNER JOIN abb01 ON daa01central = abb01id " +
                getSamWhere().getWherePadrao("WHERE", Daa01.class) + " " +
                "AND abb0102central IN (:idsDocsOrigem) " +
                "AND daa01rp = 0 AND daa01previsao = 0 AND daa01banco IS NOT NULL";

        return getAcessoAoBanco().obterListaDeLong(sqlDerivados, Parametro.criar("idsDocsOrigem", idsDocsOrigem));
    }

    private String montarCodigoBarras(Long fatorVencimento, BigDecimal valor, String agencia, String conta, String nossoNumero, String carteira) {
        StringBuilder cbLeitor = new StringBuilder();
        cbLeitor.append("341");
        cbLeitor.append("9");
        cbLeitor.append(formatarCampo("" + fatorVencimento, 4));
        cbLeitor.append(formatarCampo("" + valor.multiply(100).longValue(), 10));
        cbLeitor.append(formatarCampo(carteira, 3));
        cbLeitor.append(formatarCampo(nossoNumero, 8));
        cbLeitor.append(calcularDACNossoNumero(agencia, conta, carteira, nossoNumero));
        cbLeitor.append(formatarCampo(agencia, 4));
        cbLeitor.append(conta);
        cbLeitor.append(modulo10(agencia + conta));
        cbLeitor.append("000");

        dacCodigoBarras = calcularDAC(cbLeitor.toString());

        return cbLeitor.toString().substring(0, 4) + dacCodigoBarras + cbLeitor.toString().substring(4);
    }

    private String montarLinhaDigitavel(Long fatorVencimento, BigDecimal valor, String agencia, String conta, String nossoNum, String carteira) {
        StringBuilder cbDigitavel = new StringBuilder();
        cbDigitavel.append(formatarCampo("341", 3));
        cbDigitavel.append("9");
        cbDigitavel.append(formatarCampo(carteira, 3));
        cbDigitavel.append(nossoNum.substring(0, 2));
        cbDigitavel.append(modulo10(cbDigitavel.toString()));

        cbDigitavel.append(nossoNum.substring(2));
        cbDigitavel.append(calcularDACNossoNumero(agencia, conta, carteira, nossoNum));
        cbDigitavel.append(agencia.substring(0, 3));
        cbDigitavel.append(modulo10(nossoNum.substring(2) + "" + calcularDACNossoNumero(agencia, conta, carteira, nossoNum) + agencia.substring(0, 3)));

        cbDigitavel.append(agencia.substring(agencia.length() - 1));
        cbDigitavel.append(conta);
        cbDigitavel.append(modulo10(agencia + conta));
        cbDigitavel.append("000");
        cbDigitavel.append(modulo10(agencia.substring(agencia.length() - 1) + conta + modulo10(agencia + conta) + "000"));

        cbDigitavel.append(dacCodigoBarras);

        cbDigitavel.append(formatarCampo("" + fatorVencimento, 4));
        cbDigitavel.append(formatarCampo("" + valor.multiply(100).longValue(), 10));

        String linha = cbDigitavel.toString();
        return linha.substring(0, 5) + "." +
                linha.substring(5, 10) + " " +
                linha.substring(10, 15) + "." +
                linha.substring(15, 21) + " " +
                linha.substring(21, 26) + "." +
                linha.substring(26, 32) + " " +
                linha.substring(32, 33) + " " +
                linha.substring(33);
    }

    private String formatarCampo(String valor, int tamanho) {
        String campo = StringUtils.extractNumbers(valor);
        return StringUtils.ajustString(campo, tamanho, '0', true);
    }

    private Long definirFatorVencimento(LocalDate data) {
        // Novo cálculo de fator de vencimento a partir do dia 22/02/2025
        LocalDate dtRef = DateUtils.parseDate("22/02/2025");
        Long fator;

        if (data >= LocalDate.of(2025, 2, 22)) { // Novo cálculo
            fator = 1000 + DateUtils.dateDiff(dtRef, data, ChronoUnit.DAYS);
        } else { // Cálculo antigo
            LocalDate dataBase = DateUtils.parseDate("07/10/1997");
            fator = DateUtils.dateDiff(dataBase, data, ChronoUnit.DAYS);
        }

        return fator;
    }

    private Integer calcularDAC(String cod) {
        int soma = 0;
        String valorFixo = "4329876543298765432987654329876543298765432";
        int count = 0;
        for (c in cod) {
            int numC = Integer.parseInt(c);
            int numF = Integer.parseInt(valorFixo.substring(count, count + 1));
            soma += (numC * numF);
            count++;
        }

        int resto = soma % 11;

        if (resto == 0 || resto == 1 || resto == 10 || resto == 11) return 1;

        return 11 - resto;
    }

    // Nessas carteiras o Itaú calcula o dígito somente com a carteira e o nosso número
    private Integer calcularDACNossoNumero(String agencia, String conta, String carteira, String nossoNumero) {
        String codigo = formatarCampo(carteira, 3) + formatarCampo(nossoNumero, 8);
        return ["126", "131", "146", "150", "168"].contains(formatarCampo(carteira, 3)) ? modulo10(codigo) : modulo10(agencia + conta + codigo);
    }

    private int modulo10(String codigo) {
        int soma = 0;
        int pesoModulo = 2;
        codigo = StringUtils.ajustString(codigo, 25, '0', true);

        for (int i = 25; i > 0; i--) {
            int num = Integer.parseInt(codigo.substring(i - 1, i)) * pesoModulo;

            if (num >= 10) {
                String n = "" + num;
                soma += Integer.parseInt(n.substring(0, 1)) + Integer.parseInt(n.substring(1));
            } else {
                soma += num;
            }

            pesoModulo = pesoModulo == 2 ? 1 : 2;
        }

        int dv = soma % 10;
        if (dv != 0) dv = 10 - dv;
        if (dv == 10) dv = 0;

        return dv;
    }
}
//meta-sis-eyJkZXNjciI6IlNDRiAtIEJvbGV0byBJdGHDuiAtIEVsIFRlY2giLCJ0aXBvIjoicmVsYXRvcmlvIn0=
//meta-sis-eyJkZXNjciI6IlNDRiAtIEJvbGV0byBJdGHDuiIsInRpcG8iOiJyZWxhdG9yaW8ifQ==
//meta-sis-eyJkZXNjciI6IlNDRiAtIEJvbGV0byBJdGHDuiIsInRpcG8iOiJyZWxhdG9yaW8ifQ==
//meta-sis-eyJkZXNjciI6IlNDRiAtIEJvbGV0byBJdGHDuiIsInRpcG8iOiJyZWxhdG9yaW8ifQ==
//meta-sis-eyJkZXNjciI6IlNDRiAtIEJvbGV0byBJdGHDuiIsInRpcG8iOiJyZWxhdG9yaW8ifQ==
