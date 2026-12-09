package pssgen.expr;

import java.util.*;

import pssgen.inst.PSSComponentInst;
import pssgen.inst.PSSEntityRefInst;
import pssgen.inst.PSSFlowRefInst;
import pssgen.inst.PSSInst;
import pssgen.inst.PSSStringInst;
import pssgen.solver.PSSDomain;
import pssgen.solver.PSSDomainMap;
import pssgen.util.PSSException;
import pssgen.value.PSSStringVal;
import pssgen.value.PSSVal;

public class PSSNotEqualExpression extends PSSExpression {

	PSSExpression	m_left;
	PSSExpression	m_right;

	public PSSNotEqualExpression(PSSExpression left, PSSExpression right) {
		m_left = left;
		m_right = right;
	}

	@Override
	public boolean isRandomable (PSSInst var) {
		boolean left_isRandomable = m_left.isRandomable(var);
		boolean right_isRandomable = m_right.isRandomable(var);
		return (left_isRandomable || right_isRandomable)
			|| PSSEqualExpression.comparesDrawnCompWithNull(m_left, m_right, var);
	}

	public PSSVal eval(PSSInst var) {
		PSSNullExpression.checkOperands("!=", m_left, m_right, var);
		PSSVal leftVal;
		PSSVal rightVal;
		try {
			leftVal = m_left.eval(var);
			rightVal = m_right.eval(var);
		} catch (PSSException e) {
			throw PSSEqualExpression.flowRefCompared(e, m_left, m_right, getText());
		}
		PSSEqualExpression.checkOperands("!=", leftVal instanceof PSSStringVal, rightVal instanceof PSSStringVal,
			m_left, m_right);
		PSSEqualExpression.checkArrayLiteralSize("!=", m_left, m_right, leftVal, rightVal);
		PSSEqualExpression.checkArraySizes("!=", m_left, m_right, leftVal, rightVal);
		PSSEqualExpression.checkCompOperands("!=", m_left, m_right, var, leftVal, rightVal, null);
		PSSEqualExpression.checkEntityRefOperands("!=", m_left, m_right, leftVal, rightVal);

		return leftVal.NotEqual(rightVal);
	}

	public PSSDomainMap deduceDomain(PSSInst var) {
		PSSDomainMap map = new PSSDomainMap();
		PSSEqualExpression.checkArrayLiteralSize("!=", m_left, m_right, var);
		PSSNullExpression.checkOperands("!=", m_left, m_right, var);
		if (m_left instanceof PSSNullExpression)
			return PSSEqualExpression.rightCompDomain("!=", m_left, m_right, var);

		PSSInst leftInst = m_left.getInst(var);
		int[] bits = PSSSelectedBits.of(m_left, leftInst, var);
		if (leftInst instanceof PSSFlowRefInst)
			throw PSSEqualExpression.flowRefCompared(null, m_left, m_right, getText());
		if (leftInst instanceof PSSComponentInst || PSSEqualExpression.otherComp(leftInst, var))
			return PSSEqualExpression.rightCompDomain("!=", m_left, m_right, var);
		if (leftInst != null) {
			PSSVal rightVal;
			try {
				rightVal = m_right.eval(var);
			} catch (PSSException e) {
				throw PSSEqualExpression.flowRefCompared(e, m_left, m_right, getText());
			}
			PSSEqualExpression.checkOperands("!=", leftInst instanceof PSSStringInst, rightVal instanceof PSSStringVal,
				m_left, m_right);
			PSSEqualExpression.checkCompOperands("!=", m_left, m_right, var, null, rightVal, leftInst);
			if (leftInst instanceof PSSEntityRefInst || PSSEqualExpression.isEntityRef(rightVal)) {
				// A reference is not random (PSS 3.1 Section 7.1): the solve checks the
				// comparison by its value.
				PSSEqualExpression.checkEntityRefOperands("!=", m_left, m_right, leftInst.toVal(), rightVal);
				return map;
			}
			PSSDomain left_domain = PSSSelectedBits.narrow(m_left, leftInst, bits, var, d -> d.reduceDomainNotEqual(rightVal));
			if (left_domain != null)
				map.add(leftInst, left_domain);
		}
		return map;
	}

	/** PSS 3.1 Table 22: bool. */
	@Override
	public PSSExprType selfType(PSSInst scope) {
		return PSSExprType.BOOL;
	}

	/** See PSSEqualExpression.equalityAt. */
	@Override
	public PSSVal evalAt(PSSInst scope, PSSExprType p) {
		return PSSEqualExpression.equalityAt(this, m_left, m_right, false, scope);
	}

	@Override
	public ArrayList<PSSInst> getInsts(PSSInst var) {
		var ret = new ArrayList<PSSInst>();
		ret.addAll(m_left.getInsts(var));
		ret.addAll(m_right.getInsts(var));
		return ret;
	}

	public String getText() {
		return m_left.getText() + "!=" + m_right.getText();
	}

	@Override
	public PSSRelation relation() {
		return new PSSRelation(PSSRelation.Op.NE, m_left, m_right);
	}
}
