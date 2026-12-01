package pssgen.model;

import java.util.*;

import pssgen.expr.PSSExpression;
import pssgen.expr.PSSTyped;
import pssgen.inst.PSSArrayInst;
import pssgen.inst.PSSInst;
import pssgen.value.PSSVal;

public class PSSDataInstModel extends PSSModel {

	//public String m_id;
	private PSSExpression m_dim_exp;	// array dimension
	private PSSExpression m_init_exp;

	public PSSDataInstModel(String id, PSSExpression dim_exp, PSSExpression init_exp) {
		super(id);
		m_dim_exp = dim_exp;
		m_init_exp = init_exp;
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
		PSSInst inst = newInst(parent_inst, type, rand);
		parent_inst.addInst(inst);

		if (m_init_exp != null) {
			// PSS 3.1 Section 8.3: the initializer is the source of an assignment to the
			// declared type
			PSSModel decl = m_dim_exp == null ? type : new PSSArrayModel(type, m_dim_exp);
			PSSExpression init = PSSExpression.expecting(m_init_exp, inst);
			PSSVal init_val = PSSTyped.assign(init, parent_inst, decl);
			inst.assign(init_val);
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
		PSSModel sized = PSSArrayModel.sizedIn(type, scope_inst);
		if (m_dim_exp == null)
			return sized.declInst(getId(), rand, scope_inst.runOrNull());
		// the size, a self-determined expression (PSS 3.1 Section 8.7.1)
		PSSVal dim_val = PSSTyped.value(m_dim_exp, scope_inst);
		return PSSArrayInst.ofElementDataType(getId(), sized, dim_val.toInt(), rand);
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
