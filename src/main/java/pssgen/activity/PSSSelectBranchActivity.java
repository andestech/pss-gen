package pssgen.activity;

import java.math.BigInteger;

import pssgen.expr.PSSExpression;
import pssgen.expr.PSSTyped;
import pssgen.inst.PSSInst;

public class PSSSelectBranchActivity extends PSSActivity {
	PSSActivity m_stmt;
	PSSExpression m_cond;
	PSSExpression m_weight;

	public PSSSelectBranchActivity(PSSActivity stmt, PSSExpression cond, PSSExpression weight) {
		m_cond = cond;
		m_weight = weight;
		m_stmt = stmt;
		m_stmt.setParent(this);
	}

	public void evalActivity(PSSInst inst) {
		m_stmt.evalActivity(inst);
	}

	/**
	 * Traverses the sub-actions recorded so far when the guard or the weight of this
	 * branch reads a value (see {@link PSSActivity#flushBefore}).
	 *
	 * @param inst the instance the select statement is evaluated in
	 */
	public void flushBeforeWeight(PSSInst inst) {
		flushBefore(inst, m_cond, m_weight);
	}

	/**
	 * PSS 3.1 Section 11.4.4.1 b): a branch is enabled when it has no guard condition or
	 * its guard condition evaluates to true.
	 *
	 * @param inst the instance the select statement is evaluated in
	 */
	public boolean isEnabled(PSSInst inst) {
		return m_cond == null || PSSTyped.value(m_cond, inst).toBool();
	}

	/**
	 * PSS 3.1 Section 11.4.4.1 d): the value of the weight expression of this branch, or
	 * 1 for a branch without one.
	 *
	 * @param inst the instance the select statement is evaluated in
	 */
	public BigInteger getWeight(PSSInst inst) {
		if (m_weight == null)
			return BigInteger.ONE;
		return PSSTyped.value(m_weight, inst).toBigInteger();
	}

	public void dump(String indent) {
		m_stmt.dump(indent + "\t");
	}
}
