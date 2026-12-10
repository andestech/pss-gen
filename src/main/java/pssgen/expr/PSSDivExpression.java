package pssgen.expr;

import java.util.*;

import pssgen.inst.PSSInst;
import pssgen.util.PSSException;
import pssgen.value.PSSVal;

public class PSSDivExpression extends PSSExpression {

	PSSExpression	m_left;
	PSSExpression	m_right;

	/** true when the operation is written in a constraint (see PSSDivExpression.zeroDivisor) */
	final boolean m_in_constraint;

	public PSSDivExpression(PSSExpression left, PSSExpression right) {
		this(left, right, false);
	}

	/**
	 * @param in_constraint whether the operation is written in a member, in-line or
	 *                      default constraint
	 */
	public PSSDivExpression(PSSExpression left, PSSExpression right, boolean in_constraint) {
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
			return leftVal.Div(rightVal);
		} catch (PSSException e) {
			throw PSSDivExpression.zeroDivisor(e, m_in_constraint, m_right, var);
		}
	}

	/** PSS 3.1 Table 22: the larger type of the operands. */
	@Override
	public PSSExprType selfType(PSSInst scope) {
		return PSSExprType.larger(m_left.selfType(scope), m_right.selfType(scope));
	}

	/** Both operands at p, then their quotient wrapped to p; see PSSTyped.arith. */
	@Override
	public PSSVal evalAt(PSSInst scope, PSSExprType p) {
		return PSSTyped.arith(this, m_left, m_right, PSSTypedArith.Op.DIV, scope, p);
	}

	@Override
	public ArrayList<PSSInst> getInsts(PSSInst var) {
		var ret = new ArrayList<PSSInst>();
		ret.addAll(m_left.getInsts(var));
		ret.addAll(m_right.getInsts(var));
		return ret;
	}

	public String getText() {
		return m_left.getText() + "/" + m_right.getText();
	}

	/** the ID of the error of a division or a modulus by zero */
	private static final String ZERO_DIVISOR = "PSS 3.1 Section 8.5.1";

	/**
	 * The failure to raise for e, the error of a division or a modulus by zero (PSS 3.1
	 * Section 8.5.1), whose divisor is divisor evaluated in scope: in a constraint, a
	 * divisor that reads a random field makes it a failure of the values drawn
	 * (PSSException.failedDraw), so the solver draws again, as for an index past the end
	 * (Section 8.6.2); any other zero divisor is e, which ends the run.
	 *
	 * @param e             an error of the operation
	 * @param in_constraint whether the operation is written in a constraint
	 * @param divisor       the right operand
	 * @param scope         the instance the operation is evaluated in
	 * @return the failure
	 */
	static PSSException zeroDivisor(PSSException e, boolean in_constraint, PSSExpression divisor, PSSInst scope) {
		return in_constraint && ZERO_DIVISOR.equals(e.getID()) && PSSPathReads.readsRandom(divisor, scope)
				? e.asFailedDraw() : e;
	}
}
