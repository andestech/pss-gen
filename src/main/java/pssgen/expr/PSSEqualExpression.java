package pssgen.expr;

import java.util.ArrayList;
import java.util.List;

import pssgen.inst.PSSActionInst;
import pssgen.inst.PSSArrayInst;
import pssgen.inst.PSSBoolInst;
import pssgen.inst.PSSComponentInst;
import pssgen.inst.PSSEntityRefInst;
import pssgen.inst.PSSFlowRefInst;
import pssgen.inst.PSSComponentRefInst;
import pssgen.inst.PSSIAggregate;
import pssgen.inst.PSSInst;
import pssgen.inst.PSSIntInst;
import pssgen.inst.PSSListInst;
import pssgen.inst.PSSRefInst;
import pssgen.inst.PSSStringInst;
import pssgen.inst.PSSStructInst;
import pssgen.model.PSSComponentModel;
import pssgen.model.PSSEntityRefModel;
import pssgen.model.PSSModel;
import pssgen.solver.PSSDomain;
import pssgen.solver.PSSDomainMap;
import pssgen.util.PSSException;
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

	/** @return the left operand */
	public PSSExpression getLeft() {
		return m_left;
	}

	/** @return the right operand */
	public PSSExpression getRight() {
		return m_right;
	}

	@Override
	public boolean isRandomable (PSSInst var) {
		boolean left_isRandomable = m_left.isRandomable(var);
		boolean right_isRandomable = m_right.isRandomable(var);
		return (left_isRandomable || right_isRandomable) || comparesDrawnCompWithNull(m_left, m_right, var);
	}

	/**
	 * True when one operand is null and the other the comp of var, which the solve of var
	 * draws (PSS 3.1 Section 13.4.5): the comparison constrains that choice although no
	 * operand is a random field. Any other comparison of comp is classified by its
	 * operands alone.
	 */
	static boolean comparesDrawnCompWithNull(PSSExpression left, PSSExpression right, PSSInst var) {
		PSSExpression other = left instanceof PSSNullExpression ? right
			: right instanceof PSSNullExpression ? left : null;
		if (other == null)
			return false;
		PSSComponentRefInst c = other.compOperand(var);
		return c != null && c.getParent() == var;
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
	 * field, an element of a collection, or the result of a function of an array type of
	 * integers, enumeration items, Booleans or strings, or of lists, arrays or maps of them, with no
	 * named size in it (see PSSRefInst.typedTemporary). A result that is held as the value
	 * of a list is not checked.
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

	/**
	 * PSS 3.1 Section 8.5.3: "It shall be illegal to compare two fixed-size arrays of
	 * different sizes." Checks the values of the operands when both are those of arrays,
	 * and their elements that are arrays in turn. An array and a value list literal are
	 * checked by checkArrayLiteralSize.
	 */
	static void checkArraySizes(String op, PSSExpression left, PSSExpression right, PSSVal leftVal, PSSVal rightVal) {
		List<PSSVal> a = arrayElements(leftVal);
		List<PSSVal> b = arrayElements(rightVal);
		if (a == null || b == null)
			return;
		if (a.size() != b.size())
			PSSMessage.Error("PSS 3.1 Section 8.5.3", (left.where().isEmpty() ? right.where() : left.where()) + "'" + op
				+ "' compares an array of " + a.size() + " elements with an array of " + b.size() + " elements: '"
				+ operandText(left) + " " + op + " " + operandText(right) + "'");
		for (int i = 0; i < a.size(); i++)
			checkArraySizes(op, left, right, a.get(i), b.get(i));
	}

	/** The elements of val when it is the value of an array, else null. */
	private static List<PSSVal> arrayElements(PSSVal val) {
		if (referent(val) != null)
			val = PSSRefVal.deref(val);
		return val instanceof PSSListVal && ((PSSListVal) val).isArray() ? ((PSSListVal) val).getValList() : null;
	}

	/**
	 * PSS 3.1 Section 8.5.3: references are compared when they are "Two expressions of
	 * the same reference type, or one expression of a reference to a derived type of the
	 * other", or "One expression of a component reference type, and the other an
	 * instance path to a component of the same type, or a derived type of it". The
	 * static type of comp is the component type of its action (Section 9.1.5); component
	 * inheritance is not supported, so the types match exactly. Only a path that ends in
	 * comp is resolved here (see compOperand), and the other operand is checked by the
	 * value it has already given, or by the field it names when it is not evaluated.
	 *
	 * @param var      the instance the comparison is evaluated in
	 * @param leftVal  the value of left, or null when it is not evaluated
	 * @param rightVal the value of right, or null when it is not evaluated
	 * @param leftInst the field left names when leftVal is null, or null
	 */
	static void checkCompOperands(String op, PSSExpression left, PSSExpression right, PSSInst var,
			PSSVal leftVal, PSSVal rightVal, PSSInst leftInst) {
		PSSComponentRefInst lc = left.compOperand(var);
		PSSComponentRefInst rc = right.compOperand(var);
		if (lc == null && rc == null)
			return;
		String text = operandText(left) + " " + op + " " + operandText(right);
		if (lc != null && rc != null) {
			PSSComponentModel lt = compType(lc);
			PSSComponentModel rt = compType(rc);
			if (lt != rt)
				PSSMessage.Error("PSS 3.1 Section 8.5.3", left.where() + "'" + op + "' compares the comp of '"
					+ actionName(lc) + "' with the comp of '" + actionName(rc)
					+ "', references to different component types: '" + text + "'");
			return;
		}
		if (lc != null)
			checkCompValue("PSS 3.1 Section 8.5.3", op, left, lc, "'" + operandText(right) + "'", rightVal, null, EQ_RULE, text);
		else
			checkCompValue("PSS 3.1 Section 8.5.3", op, right, rc, "'" + operandText(left) + "'", leftVal, leftInst, EQ_RULE, text);
	}

	/**
	 * PSS 3.1 Section 8.5.3: a component reference variable is compared with "An
	 * expression of the same reference type", an instance path to a component of its
	 * type, or null; Section 8.5.9 holds an element of the array on the right of 'in' to
	 * the same rule. Component inheritance is not supported, so the types match exactly.
	 *
	 * @param op       "==", "!=" or "in"
	 * @param leftVal  the value of left
	 * @param rightVal the value of right
	 */
	static void checkEntityRefOperands(String op, PSSExpression left, PSSExpression right, PSSVal leftVal,
			PSSVal rightVal) {
		boolean l = isEntityRef(leftVal);
		boolean r = isEntityRef(rightVal);
		if (!l && !r)
			return;
		PSSEntityRefModel ref = (PSSEntityRefModel) (l ? leftVal : rightVal).getTypeModel();
		PSSVal other = l ? rightVal : leftVal;
		PSSExpression refSide = l ? left : right;
		PSSModel t = ref.entityType();
		// The right side of 'in' is a collection; a reference there is one of its elements.
		String refText = !l && op.equals("in") ? "the element " + rightVal.getText() + " of '" + operandText(right) + "'"
				: "'" + operandText(refSide) + "'";
		String head = (refSide.where().isEmpty() ? (l ? right : left).where() : refSide.where()) + "'" + op
				+ "' compares " + refText + " of type '" + ref.getId() + "' with '" + operandText(l ? right : left)
				+ "'";
		String text = operandText(left) + " " + op + " " + operandText(right);
		String section = op.equals("in") ? "PSS 3.1 Section 8.5.9" : "PSS 3.1 Section 8.5.3";
		String rule = "a reference is compared only with a reference or an instance path of its component type, or"
				+ " null: '" + text + "'";
		if (isEntityRef(other)) {
			PSSEntityRefModel o = (PSSEntityRefModel) other.getTypeModel();
			if (o.entityType() != t)
				PSSMessage.Error(section, head + " of type '" + o.getId() + "'; " + rule);
			return;
		}
		// null, also as the value of a reference parameter given null
		if (PSSRefVal.isNull(other))
			return;
		PSSInst o = other instanceof PSSRefVal ? ((PSSRefVal) other).getInst() : null;
		if (!(o instanceof PSSComponentInst))
			PSSMessage.Error(section, head + ", which is neither a component instance nor a"
					+ " reference; " + rule);
		if (o.getTypeModel() != t)
			PSSMessage.Error(section, head + ", an instance of '" + o.getTypeModel().getId() + "'; "
					+ rule);
	}

	/** True when val is the value of a component reference variable. */
	static boolean isEntityRef(PSSVal val) {
		return val instanceof PSSRefVal && val.getTypeModel() instanceof PSSEntityRefModel;
	}

	/** The rule of Section 8.5.3 on comparing a component reference. */
	static final String EQ_RULE = "a component reference is compared only with an instance or a reference of its type";

	/**
	 * Stops when a value compared with comp is no component reference of the type of
	 * comp (PSS 3.1 Section 8.5.3); a reference to an instance is checked by the type of
	 * the instance, any other value is of no component reference type.
	 *
	 * @param section  the section of the message
	 * @param op       the operator, as written
	 * @param compSide the operand that reads comp, whose location the message has
	 * @param comp     the comp field
	 * @param other    the value compared, as the message names it: its text in quotes
	 * @param val      the value compared, or null when it is not evaluated
	 * @param inst     the field the value is read from when val is null, or null
	 * @param rule     the rule the message states
	 * @param text     the text of the comparison
	 */
	static void checkCompValue(String section, String op, PSSExpression compSide, PSSComponentRefInst comp,
			String other, PSSVal val, PSSInst inst, String rule, String text) {
		PSSComponentModel t = compType(comp);
		if (t == null)
			return;
		PSSInst o;
		if (val instanceof PSSRefVal && ((PSSRefVal) val).getInst() == null)
			return;
		if (val != null)
			o = val instanceof PSSRefVal ? ((PSSRefVal) val).getInst() : null;
		else if (inst instanceof PSSRefInst && ((PSSRefInst) inst).referenceOrNull() == null)
			return;
		else if (inst != null)
			o = inst instanceof PSSRefInst ? ((PSSRefInst) inst).referenceOrNull() : inst;
		else
			return;
		String head = compSide.where() + "'" + op + "' compares the comp of '" + actionName(comp)
			+ "', a reference to component type '" + t.getId() + "', with " + other + ", ";
		if (!(o instanceof PSSComponentInst))
			PSSMessage.Error(section, head + "which is neither a component instance nor a component reference; "
				+ rule + ": '" + text + "'");
		if (o.getTypeModel() != t)
			PSSMessage.Error(section, head + "an instance of '" + o.getTypeModel().getId() + "'; " + rule + ": '"
				+ text + "'");
	}

	/**
	 * True when inst is the comp of an action other than var, the action whose solve
	 * the comparison is part of: that solve draws only the comp of var, so a comp of
	 * another action is a value there, as an instance path is.
	 */
	static boolean otherComp(PSSInst inst, PSSInst var) {
		return inst instanceof PSSComponentRefInst && inst.getParent() instanceof PSSActionInst
			&& inst.getParent() != var;
	}

	/**
	 * The domains of a comparison whose left operand is no field of the solve of var: an
	 * instance path to a component, or the comp of another action (see otherComp). With
	 * the comp of var on the right, the comparison constrains that comp as it does
	 * written on the left; otherwise it gives no domain and the solve checks it.
	 *
	 * @param op    "==" or "!="
	 * @param left  the instance path
	 * @param right the other operand
	 * @param var   the instance the comparison is evaluated in
	 * @return the domains
	 */
	static PSSDomainMap rightCompDomain(String op, PSSExpression left, PSSExpression right, PSSInst var) {
		PSSDomainMap map = new PSSDomainMap();
		PSSComponentRefInst rc = right.compOperand(var);
		if (rc == null || rc.getParent() != var)
			return map;
		PSSVal leftVal = left.eval(var);
		checkCompOperands(op, left, right, var, leftVal, null, null);
		PSSDomain domain = rc.getInitDomain();
		map.add(rc, op.equals("==") ? domain.reduceDomainEqual(leftVal) : domain.reduceDomainNotEqual(leftVal));
		return map;
	}

	/** The component type of the action that comp belongs to. */
	private static PSSComponentModel compType(PSSComponentRefInst comp) {
		return PSSComponentRefInst.contextType((PSSActionInst) comp.getParent());
	}

	/** The action that comp belongs to, as "component::action". */
	private static String actionName(PSSComponentRefInst comp) {
		PSSComponentModel t = compType(comp);
		return (t == null ? "" : t.getId() + "::") + comp.getParent().getType();
	}

	/**
	 * The error that ends an equality or inequality that reads a flow object reference as
	 * a value (see PSSFlowRefInst.toVal), located at its first operand that has a
	 * location, or e itself when e is another error.
	 *
	 * @param e     the error raised while an operand is evaluated, or null when the left
	 *              operand is a reference
	 * @param left  the left operand
	 * @param right the right operand
	 * @param text  the comparison as written
	 * @return the error to throw
	 */
	static RuntimeException flowRefCompared(PSSException e, PSSExpression left, PSSExpression right, String text) {
		if (e != null && !PSSFlowRefInst.readAsValue(e))
			return e;
		return PSSFlowRefInst.compared(left.where().isEmpty() ? right.where() : left.where(), text);
	}

	/**
	 * The text of operand e for a message: a string literal keeps its quotes.
	 *
	 * @param e an operand
	 * @return its text
	 */
	public static String operandText(PSSExpression e) {
		if (e instanceof PSSPrimaryExpression && ((PSSPrimaryExpression) e).m_val instanceof PSSStringVal)
			return "\"" + e.getText() + "\"";
		return e.getText();
	}

	public PSSVal eval(PSSInst var) {
		PSSNullExpression.checkOperands("==", m_left, m_right, var);
		PSSVal leftVal;
		PSSVal rightVal;
		try {
			leftVal = m_left.eval(var);
			rightVal = m_right.eval(var);
		} catch (PSSException e) {
			throw flowRefCompared(e, m_left, m_right, getText());
		}
		checkOperands("==", leftVal instanceof PSSStringVal, rightVal instanceof PSSStringVal, m_left, m_right);
		checkArrayLiteralSize("==", m_left, m_right, leftVal, rightVal);
		checkArraySizes("==", m_left, m_right, leftVal, rightVal);
		checkCompOperands("==", m_left, m_right, var, leftVal, rightVal, null);
		checkEntityRefOperands("==", m_left, m_right, leftVal, rightVal);

		return leftVal.Equal(rightVal);
	}

	public PSSDomainMap deduceDomain(PSSInst var) {
		PSSDomainMap map = new PSSDomainMap();
		checkArrayLiteralSize("==", m_left, m_right, var);
		PSSNullExpression.checkOperands("==", m_left, m_right, var);
		if (m_left instanceof PSSNullExpression)
			return rightCompDomain("==", m_left, m_right, var);

		PSSInst leftInst = m_left.getInst(var);
		int[] bits = PSSSelectedBits.of(m_left, leftInst, var);
		if (leftInst instanceof PSSFlowRefInst)
			throw flowRefCompared(null, m_left, m_right, getText());
		if (leftInst instanceof PSSComponentInst || otherComp(leftInst, var))
			return rightCompDomain("==", m_left, m_right, var);
		if (leftInst != null) {
			PSSVal rightVal;
			try {
				rightVal = m_right.eval(var);
			} catch (PSSException e) {
				throw flowRefCompared(e, m_left, m_right, getText());
			}
			checkOperands("==", leftInst instanceof PSSStringInst, rightVal instanceof PSSStringVal, m_left, m_right);
			checkCompOperands("==", m_left, m_right, var, null, rightVal, leftInst);
			if (leftInst instanceof PSSEntityRefInst || isEntityRef(rightVal)) {
				// A reference is not random (PSS 3.1 Section 7.1): the solve checks the
				// comparison by its value.
				checkEntityRefOperands("==", m_left, m_right, leftInst.toVal(), rightVal);
				return map;
			}
			if (leftInst instanceof PSSIAggregate) {
				narrowParts(leftInst, rightVal, map);
				return map;
			}
			PSSDomain left_domain = PSSSelectedBits.narrow(m_left, leftInst, bits, var, d -> d.reduceDomainEqual(rightVal));
			if (left_domain != null)
				map.add(leftInst, left_domain);
		}
		return map;
	}

	/**
	 * PSS 3.1 Section 8.5.3: "Aggregate operands are compared element-by-element to assess
	 * equality." Gives each integer, Boolean, enumeration and string field that inst
	 * comprises the domain that '==' with the matching part of val leaves it: the elements
	 * of an array or a list match in their order, the fields of a struct of one type in
	 * theirs. A part with no match (a list of another size, a struct of another type) is
	 * given no domain, nor is a map or a set: the evaluation of the comparison decides
	 * on those.
	 *
	 * @param inst the field that the left operand names, or a part of it
	 * @param val  the value of the right operand, or the matching part of it
	 * @param map  the domains, to add to
	 */
	private static void narrowParts(PSSInst inst, PSSVal val, PSSDomainMap map) {
		if (inst instanceof PSSArrayInst || inst instanceof PSSListInst) {
			List<PSSInst> parts = inst instanceof PSSArrayInst ? ((PSSArrayInst) inst).elements()
				: ((PSSListInst) inst).elements();
			PSSVal list = referent(val) != null ? PSSRefVal.deref(val) : val;
			if (!(list instanceof PSSListVal) || ((PSSListVal) list).getValList().size() != parts.size())
				return;
			for (int i = 0; i < parts.size(); i++)
				narrowParts(parts.get(i), ((PSSListVal) list).getValList().get(i), map);
		} else if (inst instanceof PSSStructInst) {
			PSSInst other = referent(val);
			if (!(other instanceof PSSStructInst) || other == inst || other.getTypeModel() != inst.getTypeModel()
					|| other.getInsts().size() != inst.getInsts().size())
				return;
			for (int i = 0; i < inst.getInsts().size(); i++)
				narrowParts(inst.getInsts().get(i), other.getInsts().get(i).toVal(), map);
		} else if (inst instanceof PSSIntInst || inst instanceof PSSBoolInst || inst instanceof PSSStringInst) {
			PSSVal v = referent(val) != null ? PSSRefVal.deref(val) : val;
			map.add(inst, inst.getInitDomain().reduceDomainEqual(v));
		}
	}

	/** The instance that val refers to, or null when val is no reference to one. */
	private static PSSInst referent(PSSVal val) {
		return val instanceof PSSRefVal ? ((PSSRefVal) val).getInst() : null;
	}

	/** PSS 3.1 Table 22: bool. */
	@Override
	public PSSExprType selfType(PSSInst scope) {
		return PSSExprType.BOOL;
	}

	/** See equalityAt. */
	@Override
	public PSSVal evalAt(PSSInst scope, PSSExprType p) {
		return equalityAt(this, m_left, m_right, true, scope);
	}

	/**
	 * '==' (equal) or '!=' at the types of PSS 3.1 Table 22: two Boolean operands each as
	 * a self-determined expression, two operands of integer types at the larger type of
	 * the two; the left operand first. Any other pair evaluates as eval does. An error
	 * raised while an operand is evaluated is reported as eval reports it. Neither
	 * operand is a string, a value list literal or a component reference, so the checks
	 * of eval have nothing to report.
	 */
	static PSSVal equalityAt(PSSExpression node, PSSExpression left, PSSExpression right, boolean equal,
			PSSInst scope) {
		PSSExprType l = left.selfType(scope);
		PSSExprType r = right.selfType(scope);
		PSSExprType p = PSSExprType.larger(l, r);
		boolean bools = l.isBool() && r.isBool();
		if (!bools && !p.isInt())
			return node.eval(scope);
		PSSVal leftVal;
		PSSVal rightVal;
		try {
			leftVal = bools ? PSSTyped.value(left, scope) : left.evalAt(scope, p);
			rightVal = bools ? PSSTyped.value(right, scope) : right.evalAt(scope, p);
		} catch (PSSException e) {
			throw flowRefCompared(e, left, right, node.getText());
		}
		if (bools)
			return equal ? leftVal.Equal(rightVal) : leftVal.NotEqual(rightVal);
		return PSSTypedArith.compare(equal ? PSSTypedArith.Rel.EQ : PSSTypedArith.Rel.NE, leftVal, rightVal, p);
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
