package Inova.formulas.spp

import br.com.multiorm.ColumnType
import br.com.multiorm.criteria.criterion.Criterions
import br.com.multitec.utils.ValidacaoException
import sam.dicdados.FormulaTipo
import sam.model.entities.ab.Abm01
import sam.model.entities.ba.Baa0101
import sam.model.entities.ab.Abp20;
import sam.server.samdev.formula.FormulaBase
import sam.server.samdev.utils.Parametro

class SPP_PP extends FormulaBase {
	
	private Baa0101 baa0101;
	
	@Override
	public FormulaTipo obterTipoFormula() {
		return FormulaTipo.SPP_PLANO_DE_PRODUCAO;
	}
	
	@Override
	public void executar() {
		baa0101 = get("baa0101");
		
		def necessidadeLiquida = baa0101.baa0101nb - baa0101.baa0101se - baa0101.baa0101rp - baa0101.baa0101oc - baa0101.baa0101op - baa0101.baa0101pp + baa0101.baa0101em;
		
		if(necessidadeLiquida < 0) necessidadeLiquida = 0;
		
		baa0101.baa0101nl = necessidadeLiquida;
		
		baa0101.baa0101ap = necessidadeLiquida;

		verificarComposicao(baa0101.baa0101comp);
	}
	private void verificarComposicao(Abp20 abp20){
		if(abp20 == null) return;

		Long idComp = abp20.abp20id;
		Abm01 abm01 = getSession().createCriteria(Abm01.class).addWhere(Criterions.eq("abm01id", abp20.abp20item.abm01id)).get(ColumnType.ENTITY);

		String sql = "SELECT abp20id FROM abp20 " +
				     "INNER JOIN abp2001 ON abp2001comp = abp20id " +
					 "WHERE abp2001proc = 149394 " +
					 "AND abp20id = :idComp";

		Long id = getSession().createQuery(sql).setParameter("idComp", idComp).getUniqueResult(ColumnType.LONG);
		if(id != null) throw new ValidacaoException("O item " + abm01.abm01codigo + " - " + abm01.abm01na + " item possui o processo default na composição, portanto, não pode ser utilizado.")
	}
}
//meta-sis-eyJ0aXBvIjoiZm9ybXVsYSIsImZvcm11bGF0aXBvIjoiODIifQ==