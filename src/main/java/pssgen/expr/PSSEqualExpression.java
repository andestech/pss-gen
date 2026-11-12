package pssgen.expr;

import java.util.ArrayList;

import pssgen.inst.PSSInst;
import pssgen.inst.PSSStringInst;
import pssgen.solver.PSSDomain;
import pssgen.solver.PSSDomainMap;
import pssgen.util.PSSMessage;
import pssgen.value.PSSStringVal;
import pssgen.value.PSSVal;

public class PSSEqualExpression extends PSSExpression {

	PSSExpression	m_left;
	PSSExpression	m_right;

	public PSSEqualExpression(PSSExpression left, PSSExpression right) {
		m_left = left;
		m_right = right;
	}

	@Override
	public boolean isRandomable (PSSInst var) {
		boolean left_isRandomable = m_left.isRandomable(var);
		boolean right_isRandomable = m_right.isRandomable(var);
		return (left_isRandomable || right_isRandomable);
	}

	/**
	 * PSS 3.0 Section 8.5.3 defines '==' and '!=' on two strings or on two operands
	 * of other types, never on a string and a number.
	 */
	static void checkOperands(String op, boolean left_string, boolean right_string,
			PSSExpression left, PSSExpression right) {
		if (left_string != right_string)
			PSSMessage.Error("PSS 3.0 Section 8.5.3", "'" + op + "' compares a string only with a string: '"
				+ operandText(left) + " " + op + " " + operandText(right) + "'");
	}

	/** The text of operand e for a message: a string literal keeps its quotes. */
	static String operandText(PSSExpression e) {
		if (e instanceof PSSPrimaryExpression && ((PSSPrimaryExpression) e).m_val instanceof PSSStringVal)
			return "\"" + e.getText() + "\"";
		return e.getText();
	}

	public PSSVal eval(PSSInst var) {
		PSSVal leftVal = expecting(m_left, m_right, var).eval(var);
		PSSVal rightVal = expecting(m_right, m_left, var).eval(var);
		checkOperands("==", leftVal instanceof PSSStringVal, rightVal instanceof PSSStringVal, m_left, m_right);

		return leftVal.Equal(rightVal);
	}

	public PSSDomainMap deduceDomain(PSSInst var) {
		PSSDomainMap map = new PSSDomainMap();

		PSSInst leftInst = m_left.getInst(var);
		if (leftInst != null) {
			PSSVal rightVal = expecting(m_right, leftInst).eval(var);
			checkOperands("==", leftInst instanceof PSSStringInst, rightVal instanceof PSSStringVal, m_left, m_right);
			PSSDomain left_domain = leftInst.getInitDomain();
			left_domain = left_domain.reduceDomainEqual(rightVal);
			map.add(leftInst, left_domain);
		}
		return map;
	}

	@Override
	public ArrayList<PSSInst> getInsts(PSSInst var) {
		var ret = new ArrayList<PSSInst>();
		ret.addAll(m_left.getInsts(var));
		ret.addAll(m_right.getInsts(var));
		return ret;
	}

	public String getText() {
		return m_left.getText() + "==" + m_right.getText();
	}

	@Override
	public PSSRelation relation() {
		return new PSSRelation(PSSRelation.Op.EQ, m_left, m_right);
	}
}
