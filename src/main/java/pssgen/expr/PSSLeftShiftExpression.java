package pssgen.expr;

import java.util.*;

import pssgen.inst.PSSInst;
import pssgen.value.PSSVal;

public class PSSLeftShiftExpression extends PSSExpression {

	PSSExpression	m_left;
	PSSExpression	m_right;

	public PSSLeftShiftExpression(PSSExpression left, PSSExpression right) {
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

		return leftVal.LeftShift(rightVal, var.run().log());
	}

	/**
	 * PSS 3.1 Table 22: the type of the left operand, when it is an integer type, whatever
	 * the type of the amount, which is self-determined.
	 */
	@Override
	public PSSExprType selfType(PSSInst scope) {
		PSSExprType l = m_left.selfType(scope);
		return l.isInt() ? l : PSSExprType.NONE;
	}

	/** The left operand at p, shifted by the self-determined right operand; see PSSTyped.shift. */
	@Override
	public PSSVal evalAt(PSSInst scope, PSSExprType p) {
		return PSSTyped.shift(this, m_left, m_right, true, scope, p);
	}

	@Override
	public ArrayList<PSSInst> getInsts(PSSInst var) {
		var ret = new ArrayList<PSSInst>();
		ret.addAll(m_left.getInsts(var));
		ret.addAll(m_right.getInsts(var));
		return ret;
	}

	public String getText() {
		return m_left.getText() + "<<" + m_right.getText();
	}
}
