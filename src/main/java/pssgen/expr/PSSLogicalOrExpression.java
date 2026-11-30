package pssgen.expr;

import java.util.*;

import pssgen.inst.PSSInst;
import pssgen.solver.PSSDomainMap;
import pssgen.value.PSSBoolVal;
import pssgen.value.PSSVal;

public class PSSLogicalOrExpression extends PSSExpression {

	PSSExpression	m_left;
	PSSExpression	m_right;

	public PSSLogicalOrExpression(PSSExpression left, PSSExpression right) {
		m_left = left;
		m_right = right;
	}

	/**
	 * Whether an operand reads a random field. PSS 3.1 Section 8.4.4 leaves the right
	 * operand out when the left one is true, and its paths need not resolve then, as in
	 * '(x >= 2 || l[x] == 5) == true': it counts as random, so that no warning about a
	 * comparison without a random field is given for an operand that is not evaluated.
	 */
	@Override
	public boolean isRandomable (PSSInst var) {
		boolean left_isRandomable = m_left.isRandomable(var);
		boolean right_isRandomable;
		try {
			right_isRandomable = m_right.isRandomable(var);
		} catch (RuntimeException e) {
			PSSVal leftVal = m_left.eval(var);
			if (!(leftVal instanceof PSSBoolVal) || !leftVal.toBool())
				throw e;
			right_isRandomable = true;
		}
		return (left_isRandomable || right_isRandomable);
	}

	/**
	 * PSS 3.1 Section 8.4.4: a true left operand is the result, and the right operand is
	 * then not evaluated. This is the evaluation of a constraint; see evalAt.
	 */
	public PSSVal eval(PSSInst var) {
		PSSVal leftVal = m_left.eval(var);
		if (leftVal instanceof PSSBoolVal && leftVal.toBool())
			return PSSBoolVal.TRUE;
		return leftVal.LogicalOr(m_right.eval(var));
	}

	/**
	 * No domain: the values drawn for the other fields do not tell which operand is to
	 * hold, so the draw is checked by eval. The propagating solver narrows the fields of
	 * a '||' (see PSSPropagator).
	 */
	public PSSDomainMap deduceDomain(PSSInst var) {
		return null;
	}

	/** PSS 3.1 Table 22: bool. */
	@Override
	public PSSExprType selfType(PSSInst scope) {
		return PSSExprType.BOOL;
	}

	/**
	 * Each operand as a self-determined expression, the left first. PSS 3.1 Section
	 * 8.4.4: a true left operand is the result, and the right operand is then neither
	 * evaluated nor typed.
	 */
	@Override
	public PSSVal evalAt(PSSInst scope, PSSExprType p) {
		PSSVal leftVal = PSSTyped.value(m_left, scope);
		if (leftVal instanceof PSSBoolVal && leftVal.toBool())
			return PSSBoolVal.TRUE;
		return leftVal.LogicalOr(PSSTyped.value(m_right, scope));
	}

	@Override
	public ArrayList<PSSInst> getInsts(PSSInst var) {
		var ret = new ArrayList<PSSInst>();
		ret.addAll(m_left.getInsts(var));
		ret.addAll(m_right.getInsts(var));
		return ret;
	}

	public String getText() {
		return m_left.getText() + "||" + m_right.getText();
	}
}
