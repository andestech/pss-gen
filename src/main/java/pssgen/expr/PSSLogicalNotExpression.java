package pssgen.expr;

import java.util.*;

import pssgen.inst.PSSFlowRefInst;
import pssgen.inst.PSSInst;
import pssgen.solver.PSSDomainMap;
import pssgen.util.PSSException;
import pssgen.value.PSSBoolVal;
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
	 * The negation of a comparison is true exactly when the comparison with the opposite
	 * operator is, and the negation of a reference of type bool to a field when
	 * '<field> == false' is. Another operand, such as 'in', '&&', '||' or a call, has no
	 * such comparison.
	 */
	@Override
	public PSSExpression asComparison(PSSInst scope) {
		PSSRelation r = m_exp.relation();
		if (r != null && r.left != null && r.right != null) {
			switch (r.op) {
				case EQ: return new PSSNotEqualExpression(r.left, r.right);
				case NE: return new PSSEqualExpression(r.left, r.right);
				case LT: return new PSSGreaterEqualExpression(r.left, r.right);
				case LE: return new PSSGreaterThanExpression(r.left, r.right);
				case GT: return new PSSLessEqualExpression(r.left, r.right);
				case GE: return new PSSLessThanExpression(r.left, r.right);
				default: return null;
			}
		}
		if (m_exp instanceof PSSRefPathExpression && m_exp.asComparison(scope) != null)
			return new PSSEqualExpression(m_exp, new PSSPrimaryExpression(PSSBoolVal.FALSE));
		return null;
	}

	/**
	 * PSS 3.1 Section 13.1.5: deduced as the comparison this negation has; without one
	 * there is no domain, and the check of the draw evaluates the negation. When the
	 * operand reads a flow object reference, the operand is evaluated first, which
	 * reports the comparison or the read of the reference as unsupported where it is
	 * written (see PSSFlowRefInst.toVal).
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
		PSSExpression comparison = asComparison(var);
		if (comparison == null)
			return null;
		try {
			return comparison.deduceDomain(var);
		} catch (RuntimeException e) {
			// An error of the operands is reported with the operator that is written.
			if (!PSSException.isFailedDraw(e))
				m_exp.eval(var);
			throw e;
		}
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
