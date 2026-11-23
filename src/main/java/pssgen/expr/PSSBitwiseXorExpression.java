package pssgen.expr;

import java.util.*;

import pssgen.inst.PSSInst;
import pssgen.value.PSSVal;

public class PSSBitwiseXorExpression extends PSSExpression {

	PSSExpression	m_left;
	PSSExpression	m_right;

	public PSSBitwiseXorExpression(PSSExpression left, PSSExpression right) {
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

		return leftVal.BitwiseXor(rightVal);
	}

	/** PSS 3.1 Table 22: the larger type of the operands. */
	@Override
	public PSSExprType selfType(PSSInst scope) {
		return PSSExprType.larger(m_left.selfType(scope), m_right.selfType(scope));
	}

	/** Both operands at p, then their bitwise exclusive or at p; see PSSTyped.arith. */
	@Override
	public PSSVal evalAt(PSSInst scope, PSSExprType p) {
		return PSSTyped.arith(this, m_left, m_right, PSSTypedArith.Op.XOR, scope, p);
	}

	@Override
	public ArrayList<PSSInst> getInsts(PSSInst var) {
		var ret = new ArrayList<PSSInst>();
		ret.addAll(m_left.getInsts(var));
		ret.addAll(m_right.getInsts(var));
		return ret;
	}

	public String getText() {
		return m_left.getText() + "^" + m_right.getText();
	}
}
