package pssgen.model;

import java.util.*;

import pssgen.inst.PSSActionInitializer;
import pssgen.expr.PSSExpression;
import pssgen.expr.PSSTyped;
import pssgen.inst.PSSActionInst;
import pssgen.inst.PSSArrayInst;
import pssgen.inst.PSSInst;
import pssgen.util.PSSException;
import pssgen.util.PSSRun;
import pssgen.value.PSSVal;

public class PSSDataInstModel extends PSSModel {

	//public String m_id;
	private PSSExpression m_dim_exp;	// array dimension
	private PSSExpression m_init_exp;
	/** the location of the declaration as "file:line:col: ", or empty */
	private String m_where = "";
	/** the initializer list of an action handle declaration, or null (PSS 3.1 Section 11.3.1.2) */
	private List<PSSActionInitializer> m_action_init;

	public PSSDataInstModel(String id, PSSExpression dim_exp, PSSExpression init_exp) {
		super(id);
		m_dim_exp = dim_exp;
		m_init_exp = init_exp;
	}

	/**
	 * Records where the declaration is written. A PSS-ERROR raised without a location
	 * while the instance is created or given its initial value gets this one (see
	 * PSSException.at).
	 *
	 * @param where the location as "file:line:col: ", or empty
	 */
	public void setWhere(String where) {
		m_where = where == null ? "" : where;
	}

	/**
	 * Gives this action handle declaration its initializer list, which each traversal of
	 * the handle applies.
	 *
	 * @param init the list, or null
	 */
	public void setActionInitializers(List<PSSActionInitializer> init) {
		m_action_init = init;
	}

	/** @return the location of the declaration as "file:line:col: ", or empty */
	public String getWhere() {
		return m_where;
	}

	/**
	 * Adds the instance this declaration declares to parent_inst and gives it its
	 * initial value.
	 *
	 * @param parent_inst the instance that holds the field
	 * @param type        the data type
	 * @param rand        true for a random field
	 * @return the new instance
	 */
	public PSSInst eval(PSSInst parent_inst, PSSModel type, boolean rand) {
		// a bind statement outside the action may have made the handle already
		PSSInst inst = parent_inst instanceof PSSActionInst
			? ((PSSActionInst) parent_inst).takeBoundHandle(getId()) : null;
		if (inst == null)
			inst = newInst(parent_inst, type, rand);
		parent_inst.addInst(inst);
		if (m_action_init != null && inst instanceof PSSActionInst)
			((PSSActionInst) inst).setDeclInitializers(m_action_init);

		if (m_init_exp != null) {
			PSSRun run = parent_inst.runOrNull();
			boolean site = run != null && run.warnsIntOverflow();
			if (site)
				run.enterSite(m_where);
			try {
				// PSS 3.1 Section 8.3: the initializer is the source of an assignment to
				// the declared type
				PSSModel decl = m_dim_exp == null ? type : new PSSArrayModel(type, m_dim_exp);
				PSSVal init_val = PSSTyped.assign(m_init_exp, parent_inst, decl);
				inst.assign(init_val);
			} catch (PSSException e) {
				throw e.at(m_where);
			} finally {
				if (site)
					run.leaveSite();
			}
		}
		return inst;
	}

	/**
	 * Creates the instance this declaration declares, without its initial value and
	 * without adding it to a parent.
	 *
	 * @param scope_inst the instance in which the array size is evaluated
	 * @param type       the data type
	 * @param rand       true for a random field
	 * @return the new instance
	 */
	public PSSInst newInst(PSSInst scope_inst, PSSModel type, boolean rand) {
		try {
			PSSModel sized = PSSArrayModel.sizedIn(type, scope_inst);
			if (m_dim_exp == null)
				return sized.declInst(getId(), rand, scope_inst.runOrNull());
			// the size, a self-determined expression (PSS 3.1 Section 8.7.1)
			PSSVal dim_val = PSSTyped.value(m_dim_exp, scope_inst);
			return PSSArrayInst.ofElementDataType(getId(), sized, dim_val.toInt(), rand);
		} catch (PSSException e) {
			throw e.at(m_where);
		}
	}

	public String getText() {
		String result = getId();
		if (m_dim_exp != null) {
			result = result.concat("[" + m_dim_exp.getText() + "]");
		}
		if (m_init_exp != null) {
			result = result.concat(" = " + m_init_exp.getText());
		}
		return result;
	}

	public void dump () {
		System.out.println("PSSDataInstModel");
	}

	public final PSSExpression getDimExp() {
		return m_dim_exp;
	}

	public final PSSExpression getInitExp() {
		return m_init_exp;
	}
}
