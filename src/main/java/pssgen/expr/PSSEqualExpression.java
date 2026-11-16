package pssgen.expr;

import java.util.ArrayList;
import java.util.List;

import pssgen.inst.PSSArrayInst;
import pssgen.inst.PSSInst;
import pssgen.inst.PSSStringInst;
import pssgen.solver.PSSDomain;
import pssgen.solver.PSSDomainMap;
import pssgen.util.PSSMessage;
import pssgen.value.PSSIntVal;
import pssgen.value.PSSListVal;
import pssgen.value.PSSRefVal;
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
	 * PSS 3.1 Section 8.5.3 defines '==' and '!=' on two strings or on two operands
	 * of other types, never on a string and a number.
	 */
	static void checkOperands(String op, boolean left_string, boolean right_string,
			PSSExpression left, PSSExpression right) {
		if (left_string != right_string)
			PSSMessage.Error("PSS 3.1 Section 8.5.3", "'" + op + "' compares a string only with a string: '"
				+ operandText(left) + " " + op + " " + operandText(right) + "'");
	}

	/**
	 * PSS 3.1 Section 8.4.2: an array and a value list literal compared with '==' or
	 * '!=' have the same number of elements. This form checks the operands as they are
	 * declared, for a constraint: the array is the instance the other operand names.
	 */
	static void checkArrayLiteralSize(String op, PSSExpression left, PSSExpression right, PSSInst var) {
		PSSExpression literal = left instanceof PSSAggregateExpression ? left
			: right instanceof PSSAggregateExpression ? right : null;
		if (literal != null)
			checkArrayLiteralSize(op, left, right, (literal == left ? right : left).getInst(var),
				(PSSAggregateExpression) literal);
	}

	/**
	 * PSS 3.1 Section 8.4.2, as checkArrayLiteralSize above, on the values of the
	 * operands: the array is any operand whose value is that of an array, such as a
	 * field or an element of a collection. The result of a function call is the value of a
	 * list and is not checked.
	 */
	static void checkArrayLiteralSize(String op, PSSExpression left, PSSExpression right, PSSVal leftVal, PSSVal rightVal) {
		PSSExpression literal = left instanceof PSSAggregateExpression ? left
			: right instanceof PSSAggregateExpression ? right : null;
		if (literal != null)
			checkArrayLiteralSize(op, left, right, literal == left ? rightVal : leftVal, (PSSAggregateExpression) literal);
	}

	/**
	 * Checks literal against array, an instance, and each element of literal that is a
	 * value list literal against the matching element of array: an element array is
	 * compared with that element literal as the whole array is with the whole literal.
	 */
	private static void checkArrayLiteralSize(String op, PSSExpression left, PSSExpression right, PSSInst array,
			PSSAggregateExpression literal) {
		if (!(array instanceof PSSArrayInst))
			return;
		PSSArrayInst a = (PSSArrayInst) array;
		checkSize(op, left, right, a.getDim(), literal);
		for (int i = 0; i < a.getDim(); i++) {
			if (literal.getList().get(i) instanceof PSSAggregateExpression)
				checkArrayLiteralSize(op, left, right, a.indexOf(new PSSIntVal(i)),
					(PSSAggregateExpression) literal.getList().get(i));
		}
	}

	/** As the instance form above, for array, a value. */
	private static void checkArrayLiteralSize(String op, PSSExpression left, PSSExpression right, PSSVal array,
			PSSAggregateExpression literal) {
		if (array instanceof PSSRefVal && ((PSSRefVal) array).getInst() != null)
			array = PSSRefVal.deref(array);
		if (!(array instanceof PSSListVal) || !((PSSListVal) array).isArray())
			return;
		List<PSSVal> elems = ((PSSListVal) array).getValList();
		checkSize(op, left, right, elems.size(), literal);
		for (int i = 0; i < elems.size(); i++) {
			if (literal.getList().get(i) instanceof PSSAggregateExpression)
				checkArrayLiteralSize(op, left, right, elems.get(i), (PSSAggregateExpression) literal.getList().get(i));
		}
	}

	private static void checkSize(String op, PSSExpression left, PSSExpression right, int n,
			PSSAggregateExpression literal) {
		int m = literal.getList().size();
		if (n != m)
			PSSMessage.Error("PSS 3.1 Section 8.4.2", "'" + op + "' compares an array of " + n
				+ " elements with a value list literal of " + m + " elements: '" + operandText(left) + " " + op + " "
				+ operandText(right) + "'");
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
		checkArrayLiteralSize("==", m_left, m_right, leftVal, rightVal);

		return leftVal.Equal(rightVal);
	}

	public PSSDomainMap deduceDomain(PSSInst var) {
		PSSDomainMap map = new PSSDomainMap();
		checkArrayLiteralSize("==", m_left, m_right, var);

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
