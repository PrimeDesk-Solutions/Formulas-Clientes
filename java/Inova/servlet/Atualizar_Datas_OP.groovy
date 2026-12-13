package Inova.servlet

import br.com.multiorm.ColumnType
import br.com.multiorm.criteria.criterion.Criterions
import br.com.multitec.utils.collections.TableMap
import br.com.multitec.utils.jackson.JSonMapperCreator
import com.fasterxml.jackson.core.type.TypeReference
import org.springframework.http.MediaType
import org.springframework.http.ResponseEntity
import sam.dto.samdev.DashboardMetadata
import sam.model.entities.ba.Bab01
import sam.server.samdev.relatorio.ServletBase

import java.util.stream.Collectors

public class Atualizar_Datas_OP extends ServletBase {

    @Override
    public String getNome() throws Exception {
        return "Atualizar Datas OP";
    }

    @Override
    public DashboardMetadata getMetadata() throws Exception {
        return null;
    }

    /*
        Recebe: { bab01ids: [..], data_inicio: "yyyyMMdd" }
        Devolve: { atualizado: true/false, mensagem: "...", quantidade: N }
        Atualiza todas as O.P numa única transação: se alguma falhar, nenhuma é alterada.
     */
    @Override
    public ResponseEntity<Object> executar() {
        TableMap retorno = new TableMap();

        try{
            session.beginTransaction();
            String req = httpServletRequest.getReader().lines().collect(Collectors.joining());
            TableMap body = JSonMapperCreator.create().read(req, new TypeReference<TableMap>() {});
            List<Object> ids = (List<Object>) body.get("bab01ids");
            String dataInicio = body.getString("data_inicio");

            if(ids == null || ids.isEmpty()) throw new Exception("Nenhuma O.P encontrada para atualização.");
            if(dataInicio == null || dataInicio.isEmpty()) throw new Exception("Data de início não informada.");

            for(Object id in ids){
                Long idOp = Long.valueOf(id.toString());
                Bab01 bab01 = getSession().createCriteria(Bab01.class)
                        .addWhere(Criterions.eq("bab01id", idOp))
                        .get(ColumnType.ENTITY);

                if(bab01 == null) throw new Exception("O.P de id " + idOp + " não encontrada.");

                TableMap jsonBab01 = bab01.bab01json != null ? bab01.bab01json : new TableMap();
                jsonBab01.put("data_inicio", dataInicio);
                bab01.setBab01json(jsonBab01);
                getSession().persist(bab01);
            }

            retorno.put("atualizado", true);
            retorno.put("quantidade", ids.size());
            retorno.put("mensagem", ids.size() + " O.P atualizada(s) com sucesso.");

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
