package pssgen.expr;

import pssgen.inst.PSSActionInst;
import pssgen.inst.PSSComponentRefInst;
import pssgen.inst.PSSEntityRefInst;
import pssgen.inst.PSSFlowRefInst;
import pssgen.inst.PSSInst;
import pssgen.inst.PSSRefInst;
import pssgen.model.PSSEntityRefModel;
import pssgen.model.PSSModel;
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
	 * the source text of the assignment, initializer or return statement whose whole
	 * source the literal is, or null
	 */
	private final String m_assigned;

	/**
	 * @param where    the location of the literal as "file:line:col: ", or empty
	 * @param assigned the source text of the assignment, initializer or return statement
	 *                 whose whole source the literal is, or null
	 */
	public PSSNullExpression(String where, String assigned) {
		super(new PSSRefVal(PSSRefModel.NULL, null));
		m_where = where == null ? "" : where;
		m_assigned = assigned;
	}

	/**
	 * The message on null used where it is not read, in the statement or declaration
	 * text.
	 */
	public static String placeText(String text) {
		return "null is a reference that refers to no entity; it is only compared with a reference by '==' or '!=',"
				+ " passed to a parameter of a reference type, or assigned to a reference: '" + text + "'";
	}

	/**
	 * Stops when e, the whole source of an assignment or a return value whose target has
	 * the type type, is null and type is no reference type: null is assigned only to a
	 * reference (PSS 3.1 Sections 7.10.1 c) and 8.3). The type of an initialized
	 * declaration is written there, so the visitor checks an initializer.
	 *
	 * @param e    the source
	 * @param type the type of the target
	 */
	public static void checkAssigned(PSSExpression e, PSSModel type) {
		if (!(e instanceof PSSNullExpression) || isReferenceType(type))
			return;
		PSSNullExpression n = (PSSNullExpression) e;
		PSSMessage.Error("PSS 3.1 Section 7.10.1", n.m_where + placeText(n.m_assigned));
	}

	/** True when t is a component reference type or a reference type category other than struct. */
	private static boolean isReferenceType(PSSModel t) {
		if (t instanceof PSSEntityRefModel)
			return true;
		return t instanceof PSSRefModel && ((PSSRefModel) t).isTypeCategory()
				&& ((PSSRefModel) t).getTypeCategory() != PSSTypeCategory.STRUCT;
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
	 * action, a component reference variable and a parameter of a reference type are
	 * references; an action handle and a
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
		if (inst instanceof PSSComponentRefInst || inst instanceof PSSEntityRefInst || isReferenceParameter(inst))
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
