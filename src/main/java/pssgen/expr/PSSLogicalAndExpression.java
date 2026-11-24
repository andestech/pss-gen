package pssgen.expr;

import java.util.*;

import pssgen.inst.PSSInst;
import pssgen.solver.PSSDomainMap;
import pssgen.value.PSSBoolVal;
import pssgen.value.PSSVal;

public class PSSLogicalAndExpression extends PSSExpression {

	PSSExpression	m_left;
	PSSExpression	m_right;

	public PSSLogicalAndExpression(PSSExpression left, PSSExpression right) {
		m_left = left;
		m_right = right;
	}

	@Override
	public boolean isRandomable (PSSInst var) {
		boolean left_isRandomable = m_left.isRandomable(var);
		boolean right_isRandomable = m_right.isRandomable(var);
		return (left_isRandomable || right_isRandomable);
	}

	public PSSVal eval(PSSInst var) {
		PSSVal result;
		PSSVal leftVal = m_left.eval(var);
		PSSVal rightVal = m_right.eval(var);

		return leftVal.LogicalAnd(rightVal);
	}

	public PSSDomainMap deduceDomain(PSSInst var) {
		m_left.deduceDomain(var);
		m_right.deduceDomain(var);
		return null;
	}

	/** PSS 3.1 Table 22: bool. */
	@Override
	public PSSExprType selfType(PSSInst scope) {
		return PSSExprType.BOOL;
	}

	/**
	 * Each operand as a self-determined expression, the left first. PSS 3.1 Section
	 * 8.4.4: a false left operand is the result, and the right operand is then neither
	 * evaluated nor typed.
	 */
	@Override
	public PSSVal evalAt(PSSInst scope, PSSExprType p) {
		PSSVal leftVal = PSSTyped.value(m_left, scope);
		if (leftVal instanceof PSSBoolVal && !leftVal.toBool())
			return PSSBoolVal.FALSE;
		return leftVal.LogicalAnd(PSSTyped.value(m_right, scope));
	}

	@Override
	public ArrayList<PSSInst> getInsts(PSSInst var) {
		var ret = new ArrayList<PSSInst>();
		ret.addAll(m_left.getInsts(var));
		ret.addAll(m_right.getInsts(var));
		return ret;
	}

	public String getText() {
		return m_left.getText() + "&&" + m_right.getText();
	}
}
