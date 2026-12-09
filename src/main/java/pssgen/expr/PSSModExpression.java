package pssgen.expr;

import java.util.*;

import pssgen.inst.PSSInst;
import pssgen.util.PSSException;
import pssgen.value.PSSVal;

public class PSSModExpression extends PSSExpression {

	PSSExpression	m_left;
	PSSExpression	m_right;

	/** true when the operation is written in a constraint (see PSSDivExpression.zeroDivisor) */
	final boolean m_in_constraint;

	public PSSModExpression(PSSExpression left, PSSExpression right) {
		this(left, right, false);
	}

	/**
	 * @param in_constraint whether the operation is written in a member, in-line or
	 *                      default constraint
	 */
	public PSSModExpression(PSSExpression left, PSSExpression right, boolean in_constraint) {
		m_left = left;
		m_right = right;
		m_in_constraint = in_constraint;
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

		try {
			return leftVal.Mod(rightVal);
		} catch (PSSException e) {
			throw PSSDivExpression.zeroDivisor(e, m_in_constraint, m_right, var);
		}
	}

	/** PSS 3.1 Table 22: the larger type of the operands. */
	@Override
	public PSSExprType selfType(PSSInst scope) {
		return PSSExprType.larger(m_left.selfType(scope), m_right.selfType(scope));
	}

	/** Both operands at p, then the remainder wrapped to p; see PSSTyped.arith. */
	@Override
	public PSSVal evalAt(PSSInst scope, PSSExprType p) {
		return PSSTyped.arith(this, m_left, m_right, PSSTypedArith.Op.MOD, scope, p);
	}

	@Override
	public ArrayList<PSSInst> getInsts(PSSInst var) {
		var ret = new ArrayList<PSSInst>();
		ret.addAll(m_left.getInsts(var));
		ret.addAll(m_right.getInsts(var));
		return ret;
	}

	public String getText() {
		return m_left.getText() + "%" + m_right.getText();
	}
}
