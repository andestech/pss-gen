package pssgen.expr;

import java.util.*;

import pssgen.inst.PSSInst;
import pssgen.solver.PSSDomain;
import pssgen.solver.PSSDomainMap;
import pssgen.value.PSSVal;

public class PSSGreaterEqualExpression extends PSSExpression {

	PSSExpression	m_left;
	PSSExpression	m_right;

	public PSSGreaterEqualExpression(PSSExpression left, PSSExpression right) {
		m_left = left;
		m_right = right;
	}

	@Override
	public boolean isRandomable (PSSInst var) {
		boolean left_isRandomable = m_left.isRandomable(var);
		boolean right_isRandomable = m_right.isRandomable(var);
		return (left_isRandomable || right_isRandomable);
	}

	@Override
	public void setLeftExpression(PSSExpression left) {
		m_left = left;
	}

	public PSSVal eval(PSSInst var) {
		PSSVal result;
		PSSVal leftVal = m_left.eval(var);
		PSSVal rightVal = m_right.eval(var);

		return leftVal.GreaterEqual(rightVal);
	}

	public PSSDomainMap deduceDomain(PSSInst var) {
		PSSDomainMap map = new PSSDomainMap();

		PSSInst leftInst = m_left.getInst(var);
		int[] bits = PSSSelectedBits.of(m_left, leftInst, var);
		if (leftInst != null) {
			PSSVal rightVal = m_right.eval(var);
			PSSDomain left_domain = PSSSelectedBits.narrow(m_left, leftInst, bits, var, d -> d.reduceDomainGreaterEqual(rightVal));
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

	/** Both operands at the larger type of the two, then compared; see PSSTyped.relation. */
	@Override
	public PSSVal evalAt(PSSInst scope, PSSExprType p) {
		return PSSTyped.relation(this, m_left, m_right, PSSTypedArith.Rel.GE, scope);
	}

	@Override
	public ArrayList<PSSInst> getInsts(PSSInst var) {
		var ret = new ArrayList<PSSInst>();
		ret.addAll(m_left.getInsts(var));
		ret.addAll(m_right.getInsts(var));
		return ret;
	}

	public String getText() {
		return m_left.getText() + ">=" + m_right.getText();
	}

	@Override
	public PSSRelation relation() {
		return new PSSRelation(PSSRelation.Op.GE, m_left, m_right);
	}
}
