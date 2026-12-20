package Inova.servlet

import br.com.multiorm.ColumnType
import br.com.multiorm.criteria.criterion.Criterions
import br.com.multitec.utils.collections.TableMap
import br.com.multitec.utils.jackson.JSonMapperCreator
import com.fasterxml.jackson.core.type.TypeReference
import org.springframework.http.MediaType
import org.springframework.http.ResponseEntity
import sam.dto.samdev.DashboardMetadata
import sam.model.entities.ba.Baa01
import sam.server.samdev.relatorio.ServletBase

import java.util.stream.Collectors

public class Atualizar_Plano_Producao extends ServletBase {

    @Override
    public String getNome() throws Exception {
        return "Atualizar_Plano_Producao";
    }

    @Override
    public DashboardMetadata getMetadata() throws Exception {
        return null;
    }

    /*
        Recebe: { idPlano: N, msg: "..." }
        Devolve: { atualizado: true/false, mensagem: "..." }
        Acrescenta a observação recebida ao final da observação do plano de produção (baa01obs).
     */
    @Override
    public ResponseEntity<Object> executar() {
        TableMap retorno = new TableMap();

        try{
            session.beginTransaction();
            String req = httpServletRequest.getReader().lines().collect(Collectors.joining());
            TableMap body = JSonMapperCreator.create().read(req, new TypeReference<TableMap>() {});
            Long idPlano = body.getLong("idPlano");
            String novaMsg = body.getString("msg");

            if(idPlano == null) throw new Exception("Nenhum plano encontrado para atualização.");
            if(novaMsg == null || novaMsg.trim().isEmpty()) throw new Exception("Observação não informada.");

            Baa01 baa01 = getSession().createCriteria(Baa01.class)
                    .addWhere(Criterions.eq("baa01id", idPlano))
                    .get(ColumnType.ENTITY);

            if(baa01 == null) throw new Exception("Plano de id " + idPlano + " não encontrado.");

            String obs = baa01.baa01obs;
            baa01.setBaa01obs(obs == null || obs.trim().isEmpty() ? novaMsg.trim() : obs + " " + novaMsg.trim());

            getSession().persist(baa01);

            retorno.put("atualizado", true);
            retorno.put("mensagem", "Plano atualizado com sucesso.");

        } catch (Exception e){
            try{
                if(session.isTransactionOpened()) getSession().rollback();
            } catch (Exception ignore){
                // Não lança erro de rollback
            }

            retorno.put("atualizado", false);
            retorno.put("mensagem", e.getMessage());
        }

        return ResponseEntity.ok()
                .contentType(MediaType.APPLICATION_JSON)
                .body(retorno);
    }
}
