package pssgen.expr;

import java.util.Collection;
import java.util.List;
import java.util.ArrayList;

import pssgen.inst.PSSComponentRefInst;
import pssgen.inst.PSSEntityRefInst;
import pssgen.inst.PSSInst;
import pssgen.inst.PSSScope;
import pssgen.solver.PSSDomain;
import pssgen.solver.PSSDomainMap;
import pssgen.util.PSSMessage;
import pssgen.value.PSSICollection;
import pssgen.value.PSSListVal;
import pssgen.value.PSSSetVal;
import pssgen.value.PSSRangeVal;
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
		PSSMemberPathElemExpression path = m_left instanceof PSSRefPathExpression
				? ((PSSRefPathExpression) m_left).getRefPath() : null;
		PSSInst item = path == null ? var.findStaticInst(m_bare_left)
				: PSSScope.findStatic(var, m_bare_left, path.getContext(), path.lexicalAt(var));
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
		int[] bits = PSSSelectedBits.of(m_left, leftInst, var);
		// A reference is not random (PSS 3.1 Section 7.1): the solve checks the
		// constraint by its value.
		if (PSSEqualExpression.otherComp(leftInst, var) || leftInst instanceof PSSEntityRefInst)
			return map;
		if (leftInst != null) {
			List<PSSVal> rightList = right(var).getValList();
			checkCompElements(var, rightList);
			if (m_right instanceof PSSOpenRangeListExpression)
				checkReferences(leftInst.toVal(), rightList);
			PSSDomain left_domain = PSSSelectedBits.narrow(m_left, leftInst, bits, var, d -> d.reduceDomainIn(rightList));
			if (left_domain != null)
				map.add(leftInst, left_domain);
		}
		return map;
	}

	@Override
	public PSSVal eval(PSSInst var) {
		checkLeft(var);
		PSSVal leftVal = m_left.eval(var);
		PSSVal rightVal = right(var);
		if (rightVal instanceof PSSListVal)
			checkCompElements(var, rightVal.getValList());
		if (PSSEqualExpression.isEntityRef(leftVal) || m_right instanceof PSSOpenRangeListExpression) {
			if (rightVal instanceof PSSSetVal)
				checkReferences(leftVal, ((PSSSetVal) rightVal).getSet());
			else if (rightVal instanceof PSSListVal)
				checkReferences(leftVal, rightVal.getValList());
		}
		return rightVal.InRange(leftVal);
	}

	/**
	 * PSS 3.1 Section 8.5.9: a reference, on the left or as an element on the right, is
	 * compared only with a component or a reference of its type. PSSGen has no
	 * collections of references, so a reference is an element only of a value list
	 * written on the right; the callers check the elements of any other collection only
	 * with a reference on the left.
	 *
	 * @param leftVal the value of the left operand
	 * @param elems   the elements of the right operand
	 */
	private void checkReferences(PSSVal leftVal, Collection<PSSVal> elems) {
		for (PSSVal e : elems)
			PSSEqualExpression.checkEntityRefOperands("in", m_left, m_right, leftVal, e);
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

	/** PSS 3.1 Section 8.5.9: a right-hand side without [...] is a collection. */
	private PSSVal right(PSSInst var) {
		PSSVal val = m_right.eval(var);
		if (m_right instanceof PSSOpenRangeListExpression)
			return val;
		if (!(val instanceof PSSICollection))
			PSSMessage.Error("PSS 3.1 Section 8.5.9",
				"The right-hand side of 'in' shall be [open_range_list] or a collection: '"
				+ PSSEqualExpression.operandText(m_left) + " in " + PSSEqualExpression.operandText(m_right) + "'");
		return val;
	}

	/** PSS 3.1 Table 22: bool. */
	@Override
	public PSSExprType selfType(PSSInst scope) {
		return PSSExprType.BOOL;
	}

	/**
	 * 'in' at the types of PSS 3.1 Table 22.
	 * <ul>
	 * <li>Over [open_range_list] or a value list literal (Table 22, "right-hand side is a
	 * value list literal or a range list"; Section 4.8.2): the left side and every item,
	 * value and bound at their common type, the largest bit size, signed only when all
	 * are; the left side first, then the items in order, each converted to that type,
	 * then compared. When the left side or an item is not of an integer type (a nested
	 * literal, a string, an enum), which is known before any operand is evaluated, the
	 * node evaluates as eval does.</li>
	 * <li>A left side of an integer type over a collection whose declared type is a list,
	 * array or set of an integer type: the left side at the larger type of it and the
	 * element type, then the collection, whose elements are converted to that type.</li>
	 * <li>Any other 'in', a map literal on the right among them (Table 23), evaluates as
	 * eval does.</li>
	 * </ul>
	 * The left side of a typed 'in' is checked before it is evaluated, as eval checks it
	 * (checkLeft). It is of an integer type, so it is no comp and the elements need no
	 * check.
	 */
	@Override
	public PSSVal evalAt(PSSInst scope, PSSExprType p) {
		PSSExprType left = m_left.selfType(scope);
		if (m_right instanceof PSSOpenRangeListExpression) {
			List<PSSOpenRangeValueExpression> items = ((PSSOpenRangeListExpression) m_right).getList();
			List<PSSExprType> types = new ArrayList<PSSExprType>();
			types.add(left);
			for (PSSOpenRangeValueExpression item : items) {
				types.add(item.m_begin.selfType(scope));
				if (item.m_end != null)
					types.add(item.m_end.selfType(scope));
			}
			PSSExprType c = PSSExprType.common(types);
			if (!c.isInt())
				return eval(scope);
			checkLeft(scope);
			PSSVal leftVal = m_left.evalAt(scope, c);
			PSSListVal list = new PSSListVal(null);
			for (PSSOpenRangeValueExpression item : items) {
				PSSVal begin = item.m_begin.evalAt(scope, c);
				if (item.m_end == null)
					list.add(begin);
				else
					list.add(new PSSRangeVal(begin.toBigInteger(), item.m_end.evalAt(scope, c).toBigInteger()));
			}
			return list.InRange(leftVal);
		}
		if (m_right.getClass() == PSSAggregateExpression.class) {
			List<PSSExpression> items = ((PSSAggregateExpression) m_right).getList();
			List<PSSExprType> types = new ArrayList<PSSExprType>();
			types.add(left);
			for (PSSExpression item : items)
				types.add(item.selfType(scope));
			PSSExprType c = PSSExprType.common(types);
			if (!c.isInt())
				return eval(scope);
			checkLeft(scope);
			PSSVal leftVal = m_left.evalAt(scope, c);
			PSSListVal list = new PSSListVal(null);
			for (PSSExpression item : items)
				list.add(item.evalAt(scope, c));
			return list.InRange(leftVal);
		}
		PSSExprType elem = PSSExprType.forModel(PSSTyped.elementType(m_right.declaredType(scope)));
		PSSExprType c = PSSExprType.larger(left, elem);
		if (!c.isInt())
			return eval(scope);
		checkLeft(scope);
		PSSVal leftVal = m_left.evalAt(scope, c);
		List<PSSVal> values = right(scope).getValList();
		PSSListVal list = new PSSListVal(null);
		if (values != null) {
			for (PSSVal v : values)
				list.add(PSSTyped.convert(v, elem, c));
		}
		return list.InRange(leftVal);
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
