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

	/**
	 * Whether an operand reads a random field. PSS 3.1 Section 8.4.4 leaves the right
	 * operand out when the left one is false, and its paths need not resolve then, as in
	 * '(x < 2 && l[x] == 2) == true': it counts as random, so that no warning about a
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
			if (!(leftVal instanceof PSSBoolVal) || leftVal.toBool())
				throw e;
			right_isRandomable = true;
		}
		return (left_isRandomable || right_isRandomable);
	}

	/**
	 * PSS 3.1 Section 8.4.4: a false left operand is the result, and the right operand is
	 * then not evaluated. This is the evaluation of a constraint; see evalAt.
	 */
	public PSSVal eval(PSSInst var) {
		PSSVal leftVal = m_left.eval(var);
		if (leftVal instanceof PSSBoolVal && !leftVal.toBool())
			return PSSBoolVal.FALSE;
		return leftVal.LogicalAnd(m_right.eval(var));
	}

	/**
	 * No domain: each operand is deduced for the errors that its deduction reports, and
	 * the draw is checked by eval. PSS 3.1 Section 8.4.4 leaves the right operand out
	 * when the left one is false, so an error of its deduction counts only when the left
	 * operand holds on the values drawn. The left operand is evaluated for that only
	 * after such an error, which keeps a deduction without one as it is.
	 */
	public PSSDomainMap deduceDomain(PSSInst var) {
		m_left.deduceDomain(var);
		try {
			m_right.deduceDomain(var);
		} catch (RuntimeException e) {
			PSSVal leftVal = m_left.eval(var);
			if (!(leftVal instanceof PSSBoolVal) || leftVal.toBool())
				throw e;
		}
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
