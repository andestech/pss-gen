package pssgen.expr;

import java.util.*;

import pssgen.inst.PSSFlowRefInst;
import pssgen.inst.PSSInst;
import pssgen.solver.PSSDomainMap;
import pssgen.util.PSSException;
import pssgen.value.PSSVal;

public class PSSLogicalNotExpression extends PSSExpression {

	PSSExpression	m_exp;

	public PSSLogicalNotExpression(PSSExpression exp) {
		m_exp = exp;
	}

	@Override
	public boolean isRandomable (PSSInst var) {
		return m_exp.isRandomable(var);
	}

	public PSSVal eval(PSSInst var) {
		PSSVal val = m_exp.eval(var);

		return val.LogicalNot();
	}

	/**
	 * A negation is not solved. When its operand reads a flow object reference, the
	 * operand is evaluated, which reports the comparison or the read of the reference as
	 * unsupported where it is written (see PSSFlowRefInst.toVal).
	 */
	@Override
	public PSSDomainMap deduceDomain(PSSInst var) {
		boolean reads_ref = false;
		try {
			for (PSSInst inst : m_exp.getInsts(var))
				reads_ref |= inst instanceof PSSFlowRefInst;
		} catch (PSSException e) {
			reads_ref = false;
		}
		if (reads_ref)
			m_exp.eval(var);
		return super.deduceDomain(var);
	}

	/** PSS 3.1 Table 22: bool. */
	@Override
	public PSSExprType selfType(PSSInst scope) {
		return PSSExprType.BOOL;
	}

	/** The operand as a self-determined expression, negated. */
	@Override
	public PSSVal evalAt(PSSInst scope, PSSExprType p) {
		return PSSTyped.value(m_exp, scope).LogicalNot();
	}

	@Override
	public ArrayList<PSSInst> getInsts(PSSInst var) {
		var ret = new ArrayList<PSSInst>();
		ret.addAll(m_exp.getInsts(var));
		return ret;
	}

	public String getText() {
		return "!" + m_exp.getText();
	}
}
