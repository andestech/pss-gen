package pssgen.expr;

import java.util.*;

import pssgen.inst.PSSInst;
import pssgen.model.PSSModel;
import pssgen.value.PSSListVal;
import pssgen.value.PSSVal;

public class PSSAggregateExpression extends PSSExpression {

	private ArrayList<PSSExpression> m_list;

	public PSSAggregateExpression() {
		m_list = new ArrayList<PSSExpression>();
	}

	@Override
	public boolean isRandomable (PSSInst var) {
		return false;
	}

	public void addExpression(PSSExpression item) {
		m_list.add(item);
	}

	/**
	 * Returns {@code true} if this is an empty aggregate literal.
	 *
	 * @return {@code true} if this is an empty aggregate literal
	 */
	public boolean isEmpty() {
		return m_list.isEmpty();
	}

	@Override
	public PSSVal eval(PSSInst var) {
		PSSListVal result = PSSListVal.ofLiteral();

		for (int i = 0; i < m_list.size(); i++) {
			PSSExpression item = m_list.get(i);

			PSSVal item_val = item.eval(var);
			result.add(item_val);
		}

		return result;
	}

	/**
	 * The value list literal without a context type (PSS 3.1 Section 4.8.2): each element
	 * as a self-determined expression, in order; with an integer type p, each element of
	 * an integer type is then converted to p as an operand of its own type. The selfType
	 * of a literal is NONE.
	 *
	 * @param scope the instance the literal is evaluated in
	 * @param p     the type the elements are converted to, or NONE
	 * @return the list of the values
	 */
	@Override
	public PSSVal evalAt(PSSInst scope, PSSExprType p) {
		PSSListVal result = PSSListVal.ofLiteral();
		for (PSSExpression item : m_list) {
			PSSExprType t = item.selfType(scope);
			result.add(PSSTyped.convert(item.evalAt(scope, t), t, p));
		}
		return result;
	}

	/**
	 * The value list literal with the context type list, array or set of elem (PSS 3.1
	 * Sections 4.8.2, 8.7.2): each element, in order, as the source of an assignment to
	 * an element of type elem. The values are not converted to elem: the store does that.
	 *
	 * @param scope the instance the literal is evaluated in
	 * @param elem  the element type
	 * @return the list of the values
	 */
	public PSSVal evalAt(PSSInst scope, PSSModel elem) {
		PSSListVal result = PSSListVal.ofLiteral();
		for (PSSExpression item : m_list)
			result.add(PSSTyped.assign(item, scope, elem));
		return result;
	}

	@Override
	public String getText() {
		String text = "";

		for (int i = 0; i < m_list.size(); i++) {
			PSSExpression item = m_list.get(i);

			if (text.length() == 0) {
				text = text.concat(item.getText());
			} else {
				text = text.concat(", " + item.getText());
			}
		}
		return "{ " + text + " }";
	}

	public final ArrayList<PSSExpression> getList() {
		return m_list;
	}
}
