package Silcon.formulas.cas

import br.com.multiorm.ColumnType
import br.com.multiorm.criteria.criterion.Criterions
import br.com.multitec.utils.ValidacaoException
import sam.model.entities.ab.Aba20
import sam.model.entities.ab.Aba2001;

import java.nio.charset.Charset
import br.com.multitec.utils.collections.TableMap
import br.com.multitec.utils.jackson.JSonMapperCreator
import sam.dicdados.FormulaTipo
import sam.dto.cadastro.CepDto
import sam.server.samdev.formula.FormulaBase

public class CAS_ConsultarCepOpenCep extends FormulaBase{
    String logradouro = "";
    String bairro = "";
    String uf = "";
    String cidade = "";
    String pais = "BRASIL";

    @Override
    public FormulaTipo obterTipoFormula() {
        return FormulaTipo.CAS_CONSULTAR_CEP;
    }

    @Override
    public void executar() {
        String cep = get("cep");

        // Ordem de consulta: OpenCEP -> ViaCEP -> repositório de dados
        // Qualquer falha na API (403, 404, 500, timeout, SSL, JSON inválido, CEP não encontrado...) passa para a próxima
        if(!consultarApiCep("https://opencep.com/v1/" + cep + ".json")){
            if(!consultarApiCep("https://viacep.com.br/ws/" + cep + "/json/")){
                buscarCepRepositorio(cep);
            }
        }

        CepDto cepDto = new CepDto();
        cepDto.logradouro = logradouro;
        cepDto.bairro = bairro;
        cepDto.uf = uf;
        cepDto.cidade = cidade;
        cepDto.pais = pais;

        put("cepDto", cepDto);
    }

    /**
     * Consulta o CEP em uma API (OpenCEP ou ViaCEP, ambas retornam o mesmo formato de JSON).
     * Retorna true se encontrou e preencheu os campos, false em qualquer erro.
     */
    private boolean consultarApiCep(String urlCep){
        HttpURLConnection connection = null;
        try {
            System.setProperty("https.protocols", "TLSv1,TLSv1.1,TLSv1.2");

            URL url = new URL(urlCep);
            connection = (HttpURLConnection) url.openConnection();
            connection.setRequestMethod("GET");
            connection.setRequestProperty("User-Agent", "Mozilla/5.0");
            connection.setRequestProperty("Accept", "application/json");
            connection.setConnectTimeout(5000);
            connection.setReadTimeout(5000);

            int responseCode = connection.getResponseCode();

            // Somente 2xx é sucesso
            if(responseCode < 200 || responseCode >= 300) return false;

            BufferedReader bufferedReader = new BufferedReader(
                    new InputStreamReader(connection.getInputStream(), Charset.forName("UTF-8"))
            );

            String inputLine;
            StringBuffer json = new StringBuffer();

            while ((inputLine = bufferedReader.readLine()) != null) {
                json.append(inputLine);
            }
            bufferedReader.close();

            TableMap tmCep = JSonMapperCreator.create().read(json.toString(), TableMap.class);

            if(tmCep == null || tmCep.size() == 0 || tmCep.get("erro") != null) return false;

            logradouro = tmCep.getString("logradouro");
            bairro = tmCep.getString("bairro");
            uf = tmCep.getString("uf");
            cidade = tmCep.getString("localidade");

            return true;

        } catch (Exception err) {
            return false;
        } finally {
            if (connection != null) {
                connection.disconnect();
            }
        }
    }

    private void buscarCepRepositorio(String cep){
        try{
            // Repositorio de dados de CEP
            Aba20 aba20 = getSession().createCriteria(Aba20.class).addWhere(Criterions.eq("aba20codigo", "001")).get(ColumnType.ENTITY);

            if(aba20 == null) interromper("Não foi encontrado repositório de dados de CEP com o código 001");

            // Linha do repositorio com o CEP
            Aba2001 aba2001 = getSession().createCriteria(Aba2001.class).addWhere(Criterions.where("aba2001rd = " + aba20.aba20id + " AND CAST(aba2001json ->> 'cep' AS text) = '" + cep + "'")).get(ColumnType.ENTITY);

            if(aba2001 == null) interromper("CEP " + cep + " não cadastrado no repositório de dados.");

            TableMap jsonAba2001 = aba2001.aba2001json != null ? aba2001.aba2001json : new TableMap();

            logradouro = jsonAba2001.getString("logradouro");
            bairro = jsonAba2001.getString("bairro");
            uf = jsonAba2001.getString("uf");
            cidade = jsonAba2001.getString("cidade");
        }catch(ValidacaoException e){
            // Mantém as mensagens do interromper() em vez de trocá-las pela genérica
            throw e;
        }catch(Exception e){
            throw new ValidacaoException("Erro ao buscar CEP no repositório de dados.")
        }
    }

}
//meta-sis-eyJ0aXBvIjoiZm9ybXVsYSIsImZvcm11bGF0aXBvIjoiMjgifQ==
//meta-sis-eyJ0aXBvIjoiZm9ybXVsYSIsImZvcm11bGF0aXBvIjoiMjgifQ==
