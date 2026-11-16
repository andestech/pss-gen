package pssgen.expr;

import java.util.List;
import java.util.ArrayList;

import pssgen.inst.PSSComponentRefInst;
import pssgen.inst.PSSInst;
import pssgen.solver.PSSDomain;
import pssgen.solver.PSSDomainMap;
import pssgen.util.PSSMessage;
import pssgen.value.PSSICollection;
import pssgen.value.PSSListVal;
import pssgen.value.PSSVal;

public class PSSInExpression extends PSSExpression {

	PSSExpression	m_left;
	PSSExpression	m_right;

	/** the left operand when it is written as a bare identifier, else null */
	private final String m_bare_left;

	public PSSInExpression(PSSExpression left, PSSExpression right) {
		this(left, right, null);
	}

	/**
	 * @param bare_left the left operand's identifier when it is written without a
	 *                  qualifier, else null
	 */
	public PSSInExpression(PSSExpression left, PSSExpression right, String bare_left) {
		m_left = left;
		m_right = right;
		m_bare_left = bare_left;
	}

	/**
	 * PSS 3.1 Section 8.5.9: the left-hand side shall not be an unqualified enum item;
	 * 'in' gives its left-hand side no expected type to resolve one against.
	 */
	private void checkLeft(PSSInst var) {
		if (m_bare_left == null || var == null)
			return;
		PSSInst item = var.findStaticInst(m_bare_left);
		if (item != null && item == m_left.getInst(var))
			PSSMessage.Error("PSS 3.1 Section 8.5.9",
				"The left-hand side of 'in' shall not be an unqualified enum item: '" + m_bare_left + "'");
	}

	@Override
	public boolean isRandomable (PSSInst var) {
		if (m_left.isRandomable(var))
			return true;
		// A rand array or list on the right is drawn with the context, so a constraint
		// that a constant is one of its elements restricts random values too.
		if (m_right instanceof PSSOpenRangeListExpression)
			return false;
		PSSInst coll = m_right.fieldInst(var);
		return coll != null && coll.isRandomable();
	}

	@Override
	public PSSDomainMap deduceDomain(PSSInst var) {
		checkLeft(var);
		PSSDomainMap map = new PSSDomainMap();
		PSSInst leftInst = m_left.getInst(var);
		if (PSSEqualExpression.otherComp(leftInst, var))
			return map;
		if (leftInst != null) {
			List<PSSVal> rightList = right(var, leftInst).getValList();
			checkCompElements(var, rightList);
			PSSDomain left_domain = leftInst.getInitDomain();
			left_domain = left_domain.reduceDomainIn(rightList);
			map.add(leftInst, left_domain);
		}
		return map;
	}

	@Override
	public PSSVal eval(PSSInst var) {
		checkLeft(var);
		PSSVal leftVal = m_left.eval(var);
		PSSVal rightVal = right(var, m_right instanceof PSSOpenRangeListExpression ? m_left.plainInst(var) : null);
		if (rightVal instanceof PSSListVal)
			checkCompElements(var, rightVal.getValList());
		return rightVal.InRange(leftVal);
	}

	/**
	 * PSS 3.1 Section 8.5.9: "The elements of the right-hand side of the in operator
	 * shall have a type compatible with the expression on the left-hand side"; with comp
	 * on the left, an element is an instance or a reference of its component type, as
	 * Section 8.5.3 has it for '=='. The elements are checked by the values already
	 * evaluated.
	 *
	 * @param var    the instance the expression is evaluated in
	 * @param values the values of the right-hand side, one for each element
	 */
	private void checkCompElements(PSSInst var, List<PSSVal> values) {
		PSSComponentRefInst comp = m_left.compOperand(var);
		if (comp == null)
			return;
		List<? extends PSSExpression> items = m_right instanceof PSSOpenRangeListExpression
			? ((PSSOpenRangeListExpression) m_right).getList()
			: m_right instanceof PSSAggregateExpression ? ((PSSAggregateExpression) m_right).getList() : null;
		String text = PSSEqualExpression.operandText(m_left) + " in " + PSSEqualExpression.operandText(m_right);
		for (int i = 0; i < values.size(); i++) {
			String other = items != null && items.size() == values.size()
				? "'" + PSSEqualExpression.operandText(items.get(i)) + "'"
				: "an element of '" + PSSEqualExpression.operandText(m_right) + "'";
			PSSEqualExpression.checkCompValue("PSS 3.1 Section 8.5.9", "in", m_left, comp, other, values.get(i), null,
				IN_RULE, text);
		}
	}

	private static final String IN_RULE = "an element of the right-hand side of 'in' has a type compatible with the"
		+ " left-hand side, for a component reference an instance or a reference of its type (PSS 3.1 Section 8.5.3)";

	/**
	 * PSS 3.1 Section 18.3 a): the expected type of the values in [...] is that of the left side.
	 * PSS 3.1 Section 8.5.9: a right-hand side without [...] is a collection.
	 */
	private PSSVal right(PSSInst var, PSSInst left) {
		if (m_right instanceof PSSOpenRangeListExpression)
			return ((PSSOpenRangeListExpression) m_right).eval(var, left);
		PSSVal val = m_right.eval(var);
		if (!(val instanceof PSSICollection))
			PSSMessage.Error("PSS 3.1 Section 8.5.9",
				"The right-hand side of 'in' shall be [open_range_list] or a collection: '"
				+ PSSEqualExpression.operandText(m_left) + " in " + PSSEqualExpression.operandText(m_right) + "'");
		return val;
	}

	@Override
	public ArrayList<PSSInst> getInsts(PSSInst var) {
		var ret = new ArrayList<PSSInst>();
		ret.addAll(m_left.getInsts(var));
		ret.addAll(m_right.getInsts(var));
		return ret;
	}

	@Override
	public String getText() {
		return m_left.getText() + " in " + m_right.getText();
	}

	@Override
	public PSSRelation relation() {
		return new PSSRelation(PSSRelation.Op.IN, m_left, m_right);
	}
}
