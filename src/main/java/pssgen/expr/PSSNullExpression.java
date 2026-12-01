package pssgen.expr;

import pssgen.inst.PSSActionInst;
import pssgen.inst.PSSComponentRefInst;
import pssgen.inst.PSSFlowRefInst;
import pssgen.inst.PSSInst;
import pssgen.inst.PSSRefInst;
import pssgen.model.PSSRefModel;
import pssgen.model.PSSTypeCategory;
import pssgen.util.PSSMessage;
import pssgen.value.PSSRefVal;

/**
 * The literal null (PSS 3.1 Section 7.10.1 c)): the value of a reference that refers to
 * no entity. Its value is a reference to no instance, which equals only another such
 * reference.
 */
public class PSSNullExpression extends PSSPrimaryExpression {

	/** the location of the literal as "file:line:col: ", or empty */
	private final String m_where;

	/**
	 * @param where the location of the literal as "file:line:col: ", or empty
	 */
	public PSSNullExpression(String where) {
		super(new PSSRefVal(PSSRefModel.NULL, null));
		m_where = where == null ? "" : where;
	}

	@Override
	public String where() {
		return m_where;
	}

	@Override
	public String getText() {
		return "null";
	}

	/**
	 * PSS 3.1 Section 8.5.3: references are compared with "An expression of a reference
	 * type and the value null". Stops when one operand of the comparison is null and the
	 * other is no reference: an integer, Boolean, string, enumeration, struct or
	 * collection value, an instance path to a component, or null itself. The comp of an
	 * action and a parameter of a reference type are references; an action handle and a
	 * flow or resource object reference are references that PSSGen does not compare with
	 * null.
	 *
	 * @param op    "==" or "!="
	 * @param left  the left operand
	 * @param right the right operand
	 * @param var   the instance the comparison is evaluated in
	 */
	static void checkOperands(String op, PSSExpression left, PSSExpression right, PSSInst var) {
		boolean l = left instanceof PSSNullExpression;
		boolean r = right instanceof PSSNullExpression;
		if (!l && !r)
			return;
		PSSExpression lit = l ? left : right;
		PSSExpression other = l ? right : left;
		String text = PSSEqualExpression.operandText(left) + " " + op + " " + PSSEqualExpression.operandText(right);
		PSSInst inst = other instanceof PSSNullExpression ? null : PSSMemberPathElemExpression.declaredInst(other, var);
		if (inst instanceof PSSComponentRefInst || isReferenceParameter(inst))
			return;
		if (inst instanceof PSSActionInst || inst instanceof PSSFlowRefInst)
			PSSMessage.Error("UNSUPPORTED", lit.where() + PSSMessage.unsupported("comparison of an action handle or a "
				+ "flow or resource object reference with null (PSS 3.1 Section 8.5.3)", text));
		PSSMessage.Error("PSS 3.1 Section 8.5.3", lit.where() + "'" + op + "' compares null with '"
			+ PSSEqualExpression.operandText(other) + "', which is not an expression of a reference type; null is "
			+ "compared only with a reference: '" + text + "'");
	}

	/** True when inst is a parameter of a reference type, such as ref component. */
	private static boolean isReferenceParameter(PSSInst inst) {
		if (!(inst instanceof PSSRefInst) || !(inst.getTypeModel() instanceof PSSRefModel))
			return false;
		PSSRefModel m = (PSSRefModel) inst.getTypeModel();
		return m.isTypeCategory() && m.getTypeCategory() != PSSTypeCategory.STRUCT;
	}
}
