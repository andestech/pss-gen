package pssgen.expr;

import java.math.BigInteger;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

import pssgen.inst.PSSInst;
import pssgen.model.PSSArrayModel;
import pssgen.model.PSSDataTypeModel;
import pssgen.model.PSSFloatTypeModel;
import pssgen.model.PSSFunctionParameter;
import pssgen.model.PSSIntModel;
import pssgen.model.PSSListModel;
import pssgen.model.PSSMapModel;
import pssgen.model.PSSModel;
import pssgen.model.PSSSetModel;
import pssgen.util.PSSException;
import pssgen.util.PSSMessage;
import pssgen.util.PSSRun;
import pssgen.value.PSSIntVal;
import pssgen.value.PSSListVal;
import pssgen.value.PSSRangeVal;
import pssgen.value.PSSVal;

/**
 * The evaluation of an expression under PSS 3.1 Section 8.7: as a self-determined
 * expression, as the source of an assignment-like context (Section 8.7.2), and the
 * shared steps of the operator nodes, which evaluate their operands at the type of
 * the expression (Section 8.7.1, Table 22).
 */
public final class PSSTyped {

	private PSSTyped() {
	}

	/**
	 * The count of a repeat statement, a self-determined expression. PSS 3.1 Sections
	 * 11.4.1.1 a) and 20.7.6.1 a): it is a non-negative integer expression, so a
	 * negative value is an error and not a loop of no iteration.
	 *
	 * @param section the section of the repeat form, as the id of the message
	 * @param where   the location of the count expression, or ""
	 * @param count   the count expression
	 * @param scope   the instance the count is evaluated in
	 * @return the value of the count
	 */
	public static PSSVal repeatCount(String section, String where, PSSExpression count, PSSInst scope) {
		PSSVal value = value(count, scope);
		if (value.toBigInteger().signum() < 0) {
			PSSMessage.Error(section, where + "the count '" + count.getText() + "' of the repeat is "
					+ value.toBigInteger() + "; it shall be a non-negative integer");
		}
		return value;
	}

	/**
	 * e as a self-determined expression: evaluated at its own type.
	 *
	 * @param e     an expression
	 * @param scope the instance e is evaluated in
	 * @return the value
	 */
	public static PSSVal value(PSSExpression e, PSSInst scope) {
		return e.evalAt(scope, e.selfType(scope));
	}

	/**
	 * e as the source of an assignment-like context whose target has the type target
	 * (PSS 3.1 Section 8.7.2): a target wider than e propagates its bit size into e, and
	 * the signedness stays that of e. A value list literal with a list, array or set
	 * target and a map literal with a map target type each element, key and value
	 * against the element, key and value type of the target (PSS 3.1 Sections 4.8.2,
	 * 4.8.3). The value is not converted to the target type: the store does that.
	 *
	 * @param e      the source
	 * @param scope  the instance e is evaluated in
	 * @param target the type of the target, or null when it has none
	 * @return the value
	 */
	public static PSSVal assign(PSSExpression e, PSSInst scope, PSSModel target) {
		PSSModel t = resolved(target);
		if (e.getClass() == PSSAggregateExpression.class) {
			PSSModel elem = elementType(t);
			if (elem != null)
				return ((PSSAggregateExpression) e).evalAt(scope, elem);
		}
		if (e.getClass() == PSSMapExpression.class && t instanceof PSSMapModel)
			return ((PSSMapExpression) e).evalAt(scope, ((PSSMapModel) t).getKeyType(), ((PSSMapModel) t).getValueType());
		return e.evalAt(scope, e.selfType(scope).assignTo(PSSExprType.forModel(t)));
	}

	/**
	 * The value v of an expression of type from, as an operand of type to (PSS 3.1
	 * Section 8.7.1, see PSSTypedArith.extend). A value that is not an integer, or a
	 * type that is not an integer type, leaves v as it is.
	 *
	 * @param v    the value
	 * @param from the type of the expression
	 * @param to   the type at which the expression is evaluated
	 * @return the value
	 */
	public static PSSVal convert(PSSVal v, PSSExprType from, PSSExprType to) {
		if (from.isInt() && to.isInt() && v instanceof PSSIntVal)
			return PSSTypedArith.extend(v.toBigInteger(), from, to);
		return v;
	}

	/**
	 * The element type of a list, array or set type, null for any other type. A named
	 * type is resolved first.
	 */
	static PSSModel elementType(PSSModel t) {
		t = resolved(t);
		if (t instanceof PSSListModel)
			return ((PSSListModel) t).getElementTypeModel();
		if (t instanceof PSSArrayModel)
			return ((PSSArrayModel) t).getElementTypeModel();
		if (t instanceof PSSSetModel)
			return ((PSSSetModel) t).getElementTypeModel();
		return null;
	}

	/**
	 * t, or the type a named type t denotes; null when the name does not resolve and for
	 * a floating-point type, which is not resolved (see PSSFloatTypeModel).
	 */
	static PSSModel resolved(PSSModel t) {
		if (!(t instanceof PSSDataTypeModel))
			return t;
		if (t instanceof PSSFloatTypeModel)
			return null;
		try {
			return ((PSSDataTypeModel) t).resolve();
		} catch (PSSException e) {
			return null;
		}
	}

	/**
	 * An arithmetic or bitwise node at p: both operands at p, the left first, then op at
	 * p. A node whose type is not an integer type, or a p that is not one, evaluates as
	 * eval does.
	 */
	static PSSVal arith(PSSExpression node, PSSExpression left, PSSExpression right, PSSTypedArith.Op op,
			PSSInst scope, PSSExprType p) {
		if (!p.isInt() || !node.selfType(scope).isInt())
			return node.eval(scope);
		PSSVal l = left.evalAt(scope, p);
		PSSVal r = right.evalAt(scope, p);
		PSSIntVal res = PSSTypedArith.apply(op, l, r, p);
		Supplier<String> text = () -> PSSExpression.writtenText(node);
		reportZeroExtended(scope, text, left, l, p);
		reportZeroExtended(scope, text, right, r, p);
		reportWrap(scope, text, exact(op, l, r), res, p);
		return res;
	}

	/**
	 * Reports, with -warn_int_overflow, an operand of type int whose negative value is
	 * zero-extended to an unsigned type p wider than int, as PSS 3.1 Section 8.7.1
	 * converts a signed operand under an unsigned type: an operand of a wider signed type
	 * would be extended from more bits, so the value at p depends on the width of int
	 * (see PSSRun.intOverflow).
	 *
	 * @param scope   the instance the node is evaluated in
	 * @param node    the node as written
	 * @param operand the operand
	 * @param at      the value of the operand at p
	 * @param p       the type the operand is evaluated at
	 */
	static void reportZeroExtended(PSSInst scope, Supplier<String> node, PSSExpression operand, PSSVal at,
			PSSExprType p) {
		if (convertedFromOwnType(operand))
			reportZeroExtended(scope, node, () -> PSSExpression.writtenText(operand), () -> operand.selfType(scope),
					at, p);
	}

	/**
	 * Whether e at a type p is the value of e at its own type converted to p: a path, a
	 * literal, a call and a cast are; an operator evaluates its operands at p itself, so
	 * its value at p is not one of its own type extended.
	 */
	private static boolean convertedFromOwnType(PSSExpression e) {
		return e instanceof PSSRefPathExpression || e instanceof PSSMemberPathElemExpression
				|| e instanceof PSSPrimaryExpression || e instanceof PSSFunctionCallExpression
				|| e instanceof PSSCastExpression;
	}

	/**
	 * As reportZeroExtended(scope, node, operand, at, p), for an operand given by its text
	 * and its type.
	 */
	static void reportZeroExtended(PSSInst scope, Supplier<String> node, Supplier<String> operand,
			Supplier<PSSExprType> from, PSSVal at, PSSExprType p) {
		if (!p.isInt() || p.isSigned() || p.width() <= PSSIntModel.INT_SIZE || !(at instanceof PSSIntVal)
				|| !at.toBigInteger().testBit(PSSIntModel.INT_SIZE - 1))
			return;
		PSSRun run = scope == null ? null : scope.runOrNull();
		if (run == null || !run.warnsIntOverflow())
			return;
		PSSExprType t = from.get();
		if (!t.isInt() || !t.isSigned() || t.width() != PSSIntModel.INT_SIZE)
			return;
		BigInteger v = at.toBigInteger();
		String subject = "'" + operand.get() + "' of '" + node.get() + "'";
		run.intOverflow("zero-extend " + subject, subject + " is the int[" + t.width() + "] value "
				+ PSSTypedArith.wrap(v, t) + ", zero-extended to bit[" + p.width() + "] as " + v);
	}

	/**
	 * The result of l op r for ADD, SUB and MUL before it is wrapped to the type of the
	 * node, l and r being values of that type; null for any other operator, which keeps
	 * every result within the type.
	 */
	private static BigInteger exact(PSSTypedArith.Op op, PSSVal l, PSSVal r) {
		switch (op) {
			case ADD:
				return l.toBigInteger().add(r.toBigInteger());
			case SUB:
				return l.toBigInteger().subtract(r.toBigInteger());
			case MUL:
				return l.toBigInteger().multiply(r.toBigInteger());
			default:
				return null;
		}
	}

	/**
	 * Reports, with -warn_int_overflow, an operator node evaluated at a type p of the
	 * width of int whose result exact is wrapped to res (see PSSRun.intOverflow). At
	 * that width an operand of type int is wrapped where a wider type would keep the
	 * value; a node at any other width is not reported.
	 *
	 * @param scope the instance the node is evaluated in
	 * @param text  the node as written
	 * @param exact the result before the wrap, or null when there is none to compare
	 * @param res   the result at p
	 * @param p     the type of the node
	 */
	static void reportWrap(PSSInst scope, Supplier<String> text, BigInteger exact, PSSVal res, PSSExprType p) {
		if (exact != null && !exact.equals(res.toBigInteger()))
			reportWrapOf(scope, text, exact.toString(), res, p);
	}

	/** As reportWrap, for a result exact before the wrap, as written, that res does not keep. */
	private static void reportWrapOf(PSSInst scope, Supplier<String> text, String exact, PSSVal res, PSSExprType p) {
		if (p.width() != PSSIntModel.INT_SIZE)
			return;
		PSSRun run = scope == null ? null : scope.runOrNull();
		if (run == null || !run.warnsIntOverflow())
			return;
		String at = (p.isSigned() ? "int" : "bit") + "[" + p.width() + "]";
		String node = "'" + text.get() + "' at " + at;
		run.intOverflow("operator " + node, node + " wraps the value " + exact + " to " + res.toBigInteger());
	}

	/**
	 * A shift node at p: the left operand at p, then the amount as a self-determined
	 * expression (PSS 3.1 Table 22). An amount whose value is not an integer value (a
	 * Boolean, a string) is taken by toInt, as eval takes every amount, so it is the
	 * error of eval. A node whose type is not an integer type, or a p that is not one,
	 * evaluates as eval does.
	 */
	static PSSVal shift(PSSExpression node, PSSExpression left, PSSExpression right, boolean to_left, PSSInst scope,
			PSSExprType p) {
		if (!p.isInt() || !node.selfType(scope).isInt())
			return node.eval(scope);
		PSSVal l = left.evalAt(scope, p);
		PSSVal amount = value(right, scope);
		BigInteger n = amount instanceof PSSIntVal ? amount.toBigInteger() : BigInteger.valueOf(amount.toInt());
		if (!to_left)
			return PSSTypedArith.shiftRight(l, n, p);
		PSSIntVal res = PSSTypedArith.shiftLeft(l, n, p);
		reportShiftLeft(scope, () -> PSSExpression.writtenText(node), l, n, res, p);
		return res;
	}

	/**
	 * Reports, as reportWrap does, v << n at p, v being a value of p, that res does not
	 * keep. A negative amount is an error and is not reported; past MAX_SHOWN_SHIFT the
	 * result before the wrap is not built but written as a power of two, a value other
	 * than 0 losing every bit there.
	 */
	private static void reportShiftLeft(PSSInst scope, Supplier<String> text, PSSVal v, BigInteger n, PSSIntVal res,
			PSSExprType p) {
		if (n.signum() < 0)
			return;
		BigInteger x = v.toBigInteger();
		if (n.compareTo(BigInteger.valueOf(MAX_SHOWN_SHIFT)) <= 0)
			reportWrap(scope, text, x.shiftLeft(n.intValue()), res, p);
		else if (x.signum() != 0)
			reportWrapOf(scope, text, x + " * 2^" + n, res, p);
	}

	/** the largest shift amount whose result before the wrap reportShiftLeft builds */
	private static final int MAX_SHOWN_SHIFT = 1 << 16;

	/**
	 * A relational node: both operands at the larger type of the two, the left first,
	 * then compared (PSS 3.1 Table 22). When that type is not an integer type, the node
	 * evaluates as eval does.
	 */
	static PSSVal relation(PSSExpression node, PSSExpression left, PSSExpression right, PSSTypedArith.Rel rel,
			PSSInst scope) {
		PSSExprType p = PSSExprType.larger(left.selfType(scope), right.selfType(scope));
		if (!p.isInt())
			return node.eval(scope);
		PSSVal l = left.evalAt(scope, p);
		PSSVal r = right.evalAt(scope, p);
		Supplier<String> text = () -> PSSExpression.writtenText(node);
		reportZeroExtended(scope, text, left, l, p);
		reportZeroExtended(scope, text, right, r, p);
		return PSSTypedArith.compare(rel, l, r, p);
	}

	/**
	 * e as the right-hand side of an assignment to the path target (PSS 3.1 Table 23,
	 * "Assignment operator": the left-hand side type): the declared type of target, as
	 * assign takes it. For a part-select of target the type step of the target comes
	 * first: bit[msb-lsb+1] where both bounds are plain (see PSSDeclaredTypes.plainBound),
	 * which are evaluated for it, an error in one stopping the assignment there (see
	 * PSSRefPathExpression.partSelectTargetType), else no type. Then the type of e is
	 * found, so that a static constant that a bound has read is read for it too, and then
	 * e is evaluated at that type widened to the target type, or at its own type where
	 * the target has none. No instance of the path of target is read or created; only its
	 * declarations are looked up.
	 *
	 * @param e      the right-hand side
	 * @param scope  the instance the assignment is executed in
	 * @param target the left-hand side
	 * @return the value
	 */
	public static PSSVal assignPath(PSSExpression e, PSSInst scope, PSSRefPathExpression target) {
		if (target.getBitSliceFrom() == null)
			return assign(e, scope, target.declaredType(scope));
		PSSExprType part = target.partSelectTargetType(scope);
		return e.evalAt(scope, e.selfType(scope).assignTo(part));
	}

	/**
	 * The type at which x op= e is evaluated, x op= e being x = x op (e) (PSS 3.1 Section
	 * 8.3) with x as its target (Section 8.7.2): for '+=', '-=', '&=' and '|=' the larger
	 * type of x and e (Table 22), which is not narrower than x; for '<<=' and '>>=' the
	 * type of x. NONE for any other operator and when x or e is not of an integer type.
	 * Nothing is evaluated.
	 *
	 * @param op    the assignment operator
	 * @param x     the type of x (its selfType)
	 * @param e     e
	 * @param scope the instance the assignment is executed in
	 * @return the type
	 */
	public static PSSExprType compoundType(String op, PSSExprType x, PSSExpression e,
			PSSInst scope) {
		switch (op) {
			case "+=":
			case "-=":
			case "&=":
			case "|=":
				return PSSExprType.larger(x, e.selfType(scope));
			case "<<=":
			case ">>=":
				return x.isInt() && e.selfType(scope).isInt() ? x : PSSExprType.NONE;
			default:
				return PSSExprType.NONE;
		}
	}

	/**
	 * e of x op= e, evaluated at p, the type compoundType gives: the shift amount of
	 * '<<=' and '>>=' as a self-determined expression (PSS 3.1 Table 22), any other e at
	 * p.
	 *
	 * @param op    the assignment operator
	 * @param e     e
	 * @param scope the instance the assignment is executed in
	 * @param p     an integer type
	 * @return the value
	 */
	public static PSSVal compoundOperand(String op, PSSExpression e, PSSInst scope, PSSExprType p) {
		return op.equals("<<=") || op.equals(">>=") ? value(e, scope) : e.evalAt(scope, p);
	}

	/**
	 * x op e at p, the type compoundType gives: left, the value of x, converted from the
	 * type of x to p as an operand (PSS 3.1 Section 8.7.1), then the operation at p, with
	 * right, the value compoundOperand gives. The value is not converted to the type of
	 * x: the store does that.
	 *
	 * @param op        the assignment operator, one compoundType gives a type for
	 * @param left      the value of x
	 * @param left_type the type of x
	 * @param right     the value of e
	 * @param p         an integer type
	 * @return the value
	 */
	public static PSSVal compound(String op, PSSVal left, PSSExprType left_type, PSSVal right,
			PSSExprType p) {
		return compound(op, left, left_type, right, p, null, null, null, null);
	}

	/**
	 * As compound(op, left, left_type, right, p), reporting a result wrapped at the width
	 * of int as reportWrap does and an operand zero-extended as reportZeroExtended does.
	 *
	 * @param scope the instance the assignment is executed in, or null to report nothing
	 * @param x     x as written
	 * @param e     e
	 * @param text  the assignment as written
	 */
	public static PSSVal compound(String op, PSSVal left, PSSExprType left_type, PSSVal right,
			PSSExprType p, PSSInst scope, Supplier<String> x, PSSExpression e, Supplier<String> text) {
		PSSVal l = convert(left, left_type, p);
		if (scope != null) {
			reportZeroExtended(scope, text, x, () -> left_type, l, p);
			if (!op.equals("<<=") && !op.equals(">>="))
				reportZeroExtended(scope, text, e, right, p);
		}
		PSSIntVal res;
		switch (op) {
			case "+=":
				res = PSSTypedArith.apply(PSSTypedArith.Op.ADD, l, right, p);
				if (scope != null)
					reportWrap(scope, text, exact(PSSTypedArith.Op.ADD, l, right), res, p);
				return res;
			case "-=":
				res = PSSTypedArith.apply(PSSTypedArith.Op.SUB, l, right, p);
				if (scope != null)
					reportWrap(scope, text, exact(PSSTypedArith.Op.SUB, l, right), res, p);
				return res;
			case "&=":
				return PSSTypedArith.apply(PSSTypedArith.Op.AND, l, right, p);
			case "|=":
				return PSSTypedArith.apply(PSSTypedArith.Op.OR, l, right, p);
			default:
				BigInteger n = right instanceof PSSIntVal ? right.toBigInteger()
						: BigInteger.valueOf(right.toInt());
				if (!op.equals("<<="))
					return PSSTypedArith.shiftRight(l, n, p);
				res = PSSTypedArith.shiftLeft(l, n, p);
				if (scope != null)
					reportShiftLeft(scope, text, l, n, res, p);
				return res;
		}
	}

	/**
	 * Whether the value sel of a match expression of type t matches the choice range, an
	 * open range list (PSS 3.1 Sections 20.7.10 and 11.4.6). The caller evaluates the
	 * selector at its own type; sel and every item and bound are then compared at their
	 * common type (Table 22, the row of 'in' over a range list): each item and bound is
	 * evaluated at that type, in order, and sel is converted to it. Null when t, or the
	 * type of an item or bound, is not an integer type, or the choice is no open range
	 * list; nothing is then evaluated.
	 *
	 * @param sel   the value of the match expression
	 * @param t     the type of the match expression
	 * @param range the choice
	 * @param scope the instance the match is evaluated in
	 * @return whether sel matches, or null
	 */
	public static Boolean matches(PSSVal sel, PSSExprType t, PSSExpression range, PSSInst scope) {
		if (!t.isInt() || range.getClass() != PSSOpenRangeListExpression.class)
			return null;
		List<PSSOpenRangeValueExpression> items = ((PSSOpenRangeListExpression) range).getList();
		List<PSSExprType> types = new ArrayList<PSSExprType>();
		types.add(t);
		for (PSSOpenRangeValueExpression item : items) {
			types.add(item.m_begin.selfType(scope));
			if (item.m_end != null)
				types.add(item.m_end.selfType(scope));
		}
		PSSExprType c = PSSExprType.common(types);
		if (!c.isInt())
			return null;
		PSSListVal list = new PSSListVal(null);
		for (PSSOpenRangeValueExpression item : items) {
			PSSVal begin = item.m_begin.evalAt(scope, c);
			if (item.m_end == null)
				list.add(begin);
			else
				list.add(new PSSRangeVal(begin.toBigInteger(),
						item.m_end.evalAt(scope, c).toBigInteger()));
		}
		return list.InRange(convert(sel, t, c)).toBool();
	}

	/**
	 * The collection a foreach statement iterates: of a value list literal of integers
	 * without a context type (PSS 3.1 Section 4.8.2) each element is evaluated as a
	 * self-determined expression and its value converted to their common type (Table 22,
	 * as for 'in'); any other collection is evaluated as a self-determined expression.
	 *
	 * @param coll  the collection expression
	 * @param scope the instance the foreach is executed in
	 * @return the value
	 */
	public static PSSVal iterated(PSSExpression coll, PSSInst scope) {
		PSSExprType c = literalType(coll, scope);
		return c != null ? coll.evalAt(scope, c) : value(coll, scope);
	}

	/**
	 * The type of the iterator of a foreach statement over coll, when it is an integer
	 * type: the common type of the elements of a value list literal (see iterated), the
	 * declared element type of a list, array or set, the declared value type of a map
	 * (PSS 3.1 Section 20.7.8). Null for any other element type and when the declared
	 * type is not found. Nothing is evaluated.
	 *
	 * @param coll  the collection expression
	 * @param scope the instance the foreach is executed in
	 * @return the type, or null
	 */
	public static PSSIntModel iteratorType(PSSExpression coll, PSSInst scope) {
		PSSExprType c = literalType(coll, scope);
		if (c != null)
			return c.model();
		PSSModel t = PSSDeclaredTypes.declared(coll.declaredType(scope));
		PSSModel elem = t instanceof PSSMapModel ? ((PSSMapModel) t).getValueType()
				: elementType(t);
		return PSSExprType.forModel(elem).model();
	}

	/**
	 * The type of the index of a foreach statement over coll, when it is an integer type:
	 * int for a list, an array and a value list literal (PSS 3.1 Section 20.7.8 d) 1)),
	 * the declared key type of a map. Null for any other key type and when the declared
	 * type is not found. Nothing is evaluated.
	 *
	 * @param coll  the collection expression
	 * @param scope the instance the foreach is executed in
	 * @return the type, or null
	 */
	public static PSSIntModel indexType(PSSExpression coll, PSSInst scope) {
		if (coll.getClass() == PSSAggregateExpression.class)
			return PSSExprType.INT32.model();
		PSSModel t = PSSDeclaredTypes.declared(coll.declaredType(scope));
		if (t instanceof PSSListModel || t instanceof PSSArrayModel)
			return PSSExprType.INT32.model();
		return t instanceof PSSMapModel
				? PSSExprType.forModel(((PSSMapModel) t).getKeyType()).model() : null;
	}

	/**
	 * The common type of the elements of coll when coll is a value list literal whose
	 * elements all have an integer type; null otherwise.
	 */
	private static PSSExprType literalType(PSSExpression coll, PSSInst scope) {
		if (coll.getClass() != PSSAggregateExpression.class)
			return null;
		List<PSSExprType> types = new ArrayList<PSSExprType>();
		for (PSSExpression item : ((PSSAggregateExpression) coll).getList())
			types.add(item.selfType(scope));
		PSSExprType c = PSSExprType.common(types);
		return c.isInt() ? c : null;
	}

	/**
	 * The value of the enum item value e (PSS 3.1 Section 8.3, an assignment-like context):
	 * e evaluated as the source of an assignment to int (Section 8.7.2), so that an operand
	 * narrower than int is extended to it. The value is not converted to int: PSSGen
	 * accepts no base type, and Section 7.5.1 c) limits the item values to the values of
	 * the base type only when one is specified, so an item keeps the value it is assigned
	 * (see the sample test_enum_wide_items). e is evaluated without an instance.
	 *
	 * @param e the value expression of the item
	 * @return the value
	 */
	public static PSSVal enumItem(PSSExpression e) {
		return enumItem(e, null);
	}

	/**
	 * As {@link #enumItem(PSSExpression)}, where the names in e resolve in scope.
	 *
	 * @param e     the value of the item
	 * @param scope the scope of the names in e, or null
	 * @return the value
	 */
	public static PSSVal enumItem(PSSExpression e, PSSInst scope) {
		return assign(e, scope, PSSExprType.INT32.model());
	}

	/**
	 * The arguments of the built-in method name of a receiver of type owner, outside a
	 * constraint (PSS 3.1 Table 23, "Function call parameters"), in order: each as the
	 * source of an assignment to its parameter type in Section 7.9 (see
	 * PSSDeclaredTypes.parameter), an argument without one, and every argument when owner
	 * is null (a receiver without a type), as a self-determined expression.
	 *
	 * @param owner the declared type of the receiver, or null
	 * @param name  the method
	 * @param args  the arguments
	 * @param scope the instance the call is evaluated in
	 * @return the values
	 */
	static List<PSSVal> methodArguments(PSSModel owner, String name, List<PSSExpression> args,
			PSSInst scope) {
		owner = PSSDeclaredTypes.declared(owner);
		List<PSSVal> vals = new ArrayList<PSSVal>();
		for (int i = 0; i < args.size(); i++) {
			PSSModel t = PSSDeclaredTypes.parameter(owner, name, i, args.size());
			vals.add(t == null ? value(args.get(i), scope) : assign(args.get(i), scope, t));
		}
		return vals;
	}

	/**
	 * An actual argument of a call of a user function, outside a constraint (PSS 3.1
	 * Table 23, "Function call parameters"): the source of an assignment to the declared
	 * type of its parameter; for a parameter without a declared data type (a generic
	 * parameter, among others), or an argument without a parameter, a self-determined
	 * expression.
	 */
	static PSSVal argument(PSSExpression arg, PSSFunctionParameter param, PSSInst scope) {
		return param != null && param.isPlainDataType() ? assign(arg, scope, param.getDataType())
				: value(arg, scope);
	}
}
