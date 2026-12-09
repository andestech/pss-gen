package pssgen.expr;

import java.math.BigInteger;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.function.Predicate;

import pssgen.inst.PSSComponentRefInst;
import pssgen.inst.PSSInst;
import pssgen.value.PSSIntVal;
import pssgen.value.PSSVal;

/**
 * A value or range bound of the domain of an integer type, which PSS 3.1 Section 7.2.1
 * d) evaluates as a self-determined expression (Section 8.7.1): eval gives the bound
 * evaluated at its own type when that is an integer type, and the value of eval of the
 * bound otherwise. The queries isRandomable, getInsts, getInst, bareName, plainInst,
 * fieldInst, compOperand, where and getText are those of the bound. The other queries
 * are answered as PSSExpression answers them: selfType gives NONE, evalAt gives eval,
 * declaredType and relation give null, and deduceDomain and setLeftExpression stop with
 * the error of PSSExpression.
 * <p>
 * The constraint solver itself works on unbounded integers: this node is the one place
 * where it reads a typed value (see linear, PSSLinear.of and TypedBoundaryTest).
 */
public final class PSSDomainBoundExpression extends PSSExpression {

	private final PSSExpression m_bound;

	private PSSDomainBoundExpression(PSSExpression bound) {
		m_bound = bound;
	}

	/**
	 * The bound as a domain holds it: bound itself when its typed value is its eval value
	 * by construction (see {@link #typedAsEval}), or when {@link #partSelectsOfPlainBounds}
	 * is false for it, as for a bound that holds a part-select with a bound that is not
	 * plain, a node of a class that partSelectsOfPlainBounds does not know, a
	 * map literal or a node of this class; else the node around it.
	 *
	 * @param bound a value or range bound as written
	 * @return the expression the domain holds for it
	 */
	public static PSSExpression of(PSSExpression bound) {
		if (typedAsEval(bound) || !partSelectsOfPlainBounds(bound))
			return bound;
		return new PSSDomainBoundExpression(bound);
	}

	/**
	 * True for the forms of bound whose value at their own type is the value of eval at
	 * every bit size, matched by class:
	 * <ul>
	 * <li>a literal: an integer literal has a value of its own type (Table 21), which a
	 * conversion to that type keeps; a Boolean or string literal has no integer type, so
	 * the node would evaluate it by eval;</li>
	 * <li>a unary '-' of an integer literal of a signed type whose value is not negative:
	 * the literal is at most 2^(N-1)-1 for its bit size N, so its negation is a value of
	 * int[N] and is not truncated.</li>
	 * </ul>
	 *
	 * @param bound a value or range bound as written
	 * @return true when bound needs no node
	 */
	static boolean typedAsEval(PSSExpression bound) {
		if (bound.getClass() == PSSPrimaryExpression.class)
			return true;
		if (bound.getClass() != PSSUnaryMinusExpression.class)
			return false;
		PSSExpression operand = ((PSSUnaryMinusExpression) bound).m_exp;
		if (operand.getClass() != PSSPrimaryExpression.class)
			return false;
		PSSVal v = ((PSSPrimaryExpression) operand).m_val;
		PSSExprType t = operand.selfType(null);
		return v instanceof PSSIntVal && t.isInt() && t.isSigned()
			&& v.toBigInteger().signum() >= 0;
	}

	/**
	 * The parts of a node of each class that PSSGen builds for an expression: its
	 * operands, the operand of a cast, the operands of 'in', the items and bounds of a
	 * range list and the items of a value list literal, the path of a call, the
	 * subscripts and arguments along a path, and the part-select bounds and path of a
	 * reference path. A class matches by its exact class; parts that are null are
	 * skipped. A part function that gives null (a reference path with a part-select bound
	 * that is not plain, a map literal, a bound node) makes the bound
	 * one that is not put in a node.
	 */
	private static final Map<Class<?>, Function<PSSExpression, List<PSSExpression>>> PARTS =
		parts();

	private static Map<Class<?>, Function<PSSExpression, List<PSSExpression>>> parts() {
		Map<Class<?>, Function<PSSExpression, List<PSSExpression>>> m =
			new HashMap<Class<?>, Function<PSSExpression, List<PSSExpression>>>();
		Function<PSSExpression, List<PSSExpression>> operands =
			x -> Arrays.asList(PSSLiterals.operands(x));
		for (Class<?> k : List.of(PSSUnaryMinusExpression.class, PSSBitwiseNotExpression.class,
				PSSLogicalNotExpression.class, PSSAddExpression.class, PSSSubExpression.class,
				PSSMulExpression.class, PSSDivExpression.class, PSSModExpression.class,
				PSSRightShiftExpression.class, PSSBitwiseAndExpression.class,
				PSSBitwiseOrExpression.class, PSSBitwiseXorExpression.class,
				PSSLogicalAndExpression.class, PSSLogicalOrExpression.class,
				PSSLessThanExpression.class, PSSLessEqualExpression.class,
				PSSGreaterThanExpression.class, PSSGreaterEqualExpression.class,
				PSSEqualExpression.class, PSSNotEqualExpression.class))
			m.put(k, operands);
		m.put(PSSPrimaryExpression.class, x -> Collections.<PSSExpression>emptyList());
		m.put(PSSNullExpression.class, x -> Collections.<PSSExpression>emptyList());
		m.put(PSSSignedNumberExpression.class, x -> Collections.<PSSExpression>emptyList());
		m.put(PSSLeftShiftExpression.class, x -> Arrays.asList(((PSSLeftShiftExpression) x).m_left,
			((PSSLeftShiftExpression) x).m_right));
		m.put(PSSBinaryExpression.class, x -> Arrays.asList(((PSSBinaryExpression) x).m_left,
			((PSSBinaryExpression) x).m_right));
		m.put(PSSInExpression.class, x -> Arrays.asList(((PSSInExpression) x).m_left,
			((PSSInExpression) x).m_right));
		m.put(PSSConditionalExpression.class, x -> Arrays.asList(((PSSConditionalExpression) x).m_cond,
			((PSSConditionalExpression) x).m_then, ((PSSConditionalExpression) x).m_else));
		m.put(PSSCastExpression.class,
			x -> Arrays.asList(((PSSCastExpression) x).m_rhs_expression));
		m.put(PSSSignedCastExpression.class,
			x -> Arrays.asList(((PSSCastExpression) x).m_rhs_expression));
		m.put(PSSComparedOperationExpression.class,
			x -> Arrays.asList(((PSSComparedOperationExpression) x).m_operation));
		m.put(PSSOpenRangeListExpression.class,
			x -> new ArrayList<PSSExpression>(((PSSOpenRangeListExpression) x).getList()));
		m.put(PSSOpenRangeValueExpression.class, x -> Arrays.asList(
			((PSSOpenRangeValueExpression) x).m_begin, ((PSSOpenRangeValueExpression) x).m_end));
		m.put(PSSAggregateExpression.class, x -> ((PSSAggregateExpression) x).getList());
		m.put(PSSFunctionCallExpression.class,
			x -> Arrays.asList(((PSSFunctionCallExpression) x).m_path));
		m.put(PSSMemberPathElemExpression.class,
			x -> pathParts((PSSMemberPathElemExpression) x));
		m.put(PSSRefPathExpression.class, x -> refParts((PSSRefPathExpression) x));
		m.put(PSSComparedPathExpression.class, x -> refParts((PSSRefPathExpression) x));
		m.put(PSSMapExpression.class, x -> null);
		m.put(PSSDomainBoundExpression.class, x -> null);
		return m;
	}

	/** The subscripts and arguments of every element of the path of e, from its first one. */
	private static List<PSSExpression> pathParts(PSSMemberPathElemExpression e) {
		while (e.m_parent != null)
			e = e.m_parent;
		List<PSSExpression> parts = new ArrayList<PSSExpression>();
		for (; e != null; e = e.m_child) {
			parts.addAll(e.indexes());
			if (e.m_function_parameter_list != null)
				parts.addAll(e.m_function_parameter_list);
		}
		return parts;
	}

	/**
	 * The part-select bounds and the path of p; null when a part-select bound is not
	 * plain: built of literals, operators and paths without a part-select, an index or a
	 * call (PSSDeclaredTypes.plainBound).
	 */
	private static List<PSSExpression> refParts(PSSRefPathExpression p) {
		PSSExpression from = p.getBitSliceFrom();
		PSSExpression to = p.getBitSliceTo();
		if ((from != null && !PSSDeclaredTypes.plainBound(from))
				|| (to != null && !PSSDeclaredTypes.plainBound(to)))
			return null;
		return Arrays.asList(from, to, p.getRefPath());
	}

	/**
	 * True when every node of x is of a class that PARTS lists and no part function of
	 * x or of a part in it gives null: x holds no part-select with a bound that is not
	 * plain, at any depth. A part-select with plain bounds has the same type at every
	 * evaluation: bit[msb-lsb+1] when its bounds name static constants only, and none when
	 * a bound reads a field (see PSSDeclaredTypes.constantBound), in which case eval of
	 * the node is eval of the bound.
	 * A node of any other class makes the result false too.
	 *
	 * @param x an expression, or null
	 * @return true when x may be put in a node
	 */
	static boolean partSelectsOfPlainBounds(PSSExpression x) {
		if (x == null)
			return true;
		Function<PSSExpression, List<PSSExpression>> parts = PARTS.get(x.getClass());
		List<PSSExpression> of = parts == null ? null : parts.apply(x);
		if (of == null)
			return false;
		for (PSSExpression part : of) {
			if (!partSelectsOfPlainBounds(part))
				return false;
		}
		return true;
	}

	/** The classes partSelectsOfPlainBounds knows. */
	static Set<Class<?>> knownClasses() {
		return Collections.unmodifiableSet(PARTS.keySet());
	}

	/** The bound as written. */
	PSSExpression bound() {
		return m_bound;
	}

	/**
	 * The bound evaluated at its own type when that is an integer type (PSSTyped.value);
	 * else eval of the bound.
	 */
	@Override
	public PSSVal eval(PSSInst var) {
		PSSExprType t = m_bound.selfType(var);
		return t.isInt() ? m_bound.evalAt(var, t) : m_bound.eval(var);
	}

	/**
	 * The linear form of this node for PSSLinear.of, or null.
	 * <p>
	 * When the type of the bound is not an integer type, eval of the node is eval of the
	 * bound, and the form is the one PSSLinear.of gives the bound without a node, with a
	 * term for each variable; null when PSSLinear does not fold the bound.
	 * <p>
	 * When the bound has an integer type t, PSSLinear folds the bound with each leaf (a
	 * literal, or a path or call to an instance that is not a variable) taken as
	 * {@link #operand}, its value extended from the type of the leaf to t; when the fold
	 * is a constant, the form is that constant wrapped to t. It is null when PSSLinear does
	 * not fold the bound, when a leaf has no integer value or type, and when the fold has
	 * variables: the value at t is the fold wrapped to t, which is no linear function of a
	 * variable.
	 * <p>
	 * That constant is eval of the node: PSSLinear folds only literals, paths and calls,
	 * unary '-', '+', '-' and '*'. Each of these operators has the larger type of its
	 * operands (Table 22), or that of its operand, so every node of a bound of type t has
	 * an integer type, and evalAt at t evaluates each operand at t: a leaf gives its
	 * value converted from its own type to t (PSSTyped.convert), which is operand, and
	 * an operator gives its result at t, the low bits of the operation on its operands at
	 * t. The low bits of a sum, difference, negation or product depend only on the low
	 * bits of the operands, so the value at t is the fold of the operands wrapped to t.
	 * Each leaf is read once, as PSSLinear reads a bound without a node.
	 *
	 * @param scope      the instance the bound is evaluated in
	 * @param isVariable the fields the solver draws
	 * @return the linear form, or null
	 */
	PSSLinear linear(PSSInst scope, Predicate<PSSInst> isVariable) {
		PSSExprType t = m_bound.selfType(scope);
		if (!t.isInt())
			return PSSLinear.of(m_bound, scope, isVariable, PSSLinear.VALUE);
		PSSLinear l = PSSLinear.of(m_bound, scope, isVariable,
			(leaf, v) -> operand(leaf, v, scope, t));
		if (l == null || !l.terms().isEmpty())
			return null;
		return PSSLinear.constant(PSSTypedArith.wrap(l.constant(), t));
	}

	/**
	 * The value v of the leaf leaf as an operand at the integer type t (PSS 3.1 Section
	 * 8.7.1, PSSTypedArith.extend), as evalAt of the leaf at t gives it: null when v is
	 * not an integer value or the type of leaf not an integer type.
	 *
	 * @param leaf  a literal, or a path or call to an instance
	 * @param v     the value of leaf
	 * @param scope the instance leaf is evaluated in
	 * @param t     the type of the bound
	 * @return the value, or null
	 */
	static BigInteger operand(PSSExpression leaf, PSSVal v, PSSInst scope, PSSExprType t) {
		PSSExprType from = leaf.selfType(scope);
		if (!(v instanceof PSSIntVal) || !from.isInt())
			return null;
		return PSSTypedArith.extend(v.toBigInteger(), from, t).toBigInteger();
	}

	@Override
	public boolean isRandomable(PSSInst var) {
		return m_bound.isRandomable(var);
	}

	@Override
	public ArrayList<PSSInst> getInsts(PSSInst var) {
		return m_bound.getInsts(var);
	}

	@Override
	public PSSInst getInst(PSSInst var) {
		return m_bound.getInst(var);
	}

	@Override
	public String bareName() {
		return m_bound.bareName();
	}

	@Override
	public PSSInst plainInst(PSSInst var) {
		return m_bound.plainInst(var);
	}

	@Override
	public int[] partSelect(PSSInst var) {
		return m_bound.partSelect(var);
	}

	@Override
	public PSSInst fieldInst(PSSInst var) {
		return m_bound.fieldInst(var);
	}

	@Override
	public PSSComponentRefInst compOperand(PSSInst var) {
		return m_bound.compOperand(var);
	}

	@Override
	public String where() {
		return m_bound.where();
	}

	@Override
	public String getText() {
		return m_bound.getText();
	}

	/**
	 * PSS 3.1 Section 7.2.1 d): "The default value of a type whose value domain does not
	 * include 0 is the smallest value in the domain." The domain is taken with the values
	 * of the type (7.2.1 e)): each item holds the values of the type within its bounds, and
	 * a range whose first bound is greater than its second holds none; an open end stands
	 * for the smallest or largest value of the type, taken here from width and sign, so
	 * the items are passed as written, before an open end is closed. The default is
	 * found only for a domain whose every bound is an integer literal or one of the
	 * operators unary '-' and '~' and binary '+', '-', '*', '&amp;', '|' and '^' on such
	 * operands, matched by class: each is evaluated as a self-determined expression, which
	 * reads no instance, calls nothing and raises no error.
	 *
	 * @param ranges     the ranges and single values of the domain as written, or null
	 * @param open_ended the open-ended items ({@code a..} as a '&gt;=' and {@code ..b} as
	 *                   a '&lt;=' without a left operand)
	 * @param width      the bit size of the type
	 * @param signed     the signedness of the type
	 * @return the smallest value of the domain when the domain holds a value and not 0;
	 *         null when it holds 0, holds no value, or has a bound of another form
	 */
	public static BigInteger smallestWithoutZero(PSSOpenRangeListExpression ranges,
			List<PSSExpression> open_ended, int width, boolean signed) {
		if (width < 1)
			return null;
		BigInteger min = signed ? BigInteger.ONE.shiftLeft(width - 1).negate() : BigInteger.ZERO;
		BigInteger max = signed ? BigInteger.ONE.shiftLeft(width - 1).subtract(BigInteger.ONE)
			: BigInteger.ONE.shiftLeft(width).subtract(BigInteger.ONE);
		List<BigInteger[]> items = new ArrayList<BigInteger[]>();
		if (ranges != null) {
			for (PSSOpenRangeValueExpression v : ranges.getList()) {
				BigInteger begin = literalValue(v.m_begin);
				BigInteger end = v.m_end == null ? begin : literalValue(v.m_end);
				if (begin == null || end == null)
					return null;
				items.add(new BigInteger[] { begin, end });
			}
		}
		for (PSSExpression item : open_ended) {
			boolean from = item.getClass() == PSSGreaterEqualExpression.class;
			if (!from && item.getClass() != PSSLessEqualExpression.class)
				return null;
			BigInteger bound = literalValue(from ? ((PSSGreaterEqualExpression) item).m_right
				: ((PSSLessEqualExpression) item).m_right);
			if (bound == null)
				return null;
			items.add(from ? new BigInteger[] { bound, max } : new BigInteger[] { min, bound });
		}
		BigInteger smallest = null;
		for (BigInteger[] item : items) {
			BigInteger lo = item[0].max(min);
			BigInteger hi = item[1].min(max);
			if (lo.compareTo(hi) > 0)
				continue;
			if (lo.signum() <= 0 && hi.signum() >= 0)
				return null;
			if (smallest == null || lo.compareTo(smallest) < 0)
				smallest = lo;
		}
		return smallest;
	}

	/**
	 * The value at its own type of a bound of the forms smallestWithoutZero lists, with
	 * the node of this class taken off; null for any other bound or a value that is not an
	 * integer.
	 */
	private static BigInteger literalValue(PSSExpression bound) {
		if (bound == null)
			return null;
		if (bound.getClass() == PSSDomainBoundExpression.class)
			bound = ((PSSDomainBoundExpression) bound).m_bound;
		if (!integerLiterals(bound))
			return null;
		PSSExprType t = bound.selfType(null);
		if (!t.isInt())
			return null;
		PSSVal v = bound.evalAt(null, t);
		return v instanceof PSSIntVal ? v.toBigInteger() : null;
	}

	/** True when every node of x is an integer literal or an operator smallestWithoutZero lists. */
	private static boolean integerLiterals(PSSExpression x) {
		Class<?> k = x.getClass();
		if (k == PSSPrimaryExpression.class)
			return ((PSSPrimaryExpression) x).m_val instanceof PSSIntVal;
		if (k != PSSUnaryMinusExpression.class && k != PSSBitwiseNotExpression.class
				&& k != PSSAddExpression.class && k != PSSSubExpression.class
				&& k != PSSMulExpression.class && k != PSSBitwiseAndExpression.class
				&& k != PSSBitwiseOrExpression.class && k != PSSBitwiseXorExpression.class)
			return false;
		for (PSSExpression op : PSSLiterals.operands(x)) {
			if (op == null || !integerLiterals(op))
				return false;
		}
		return true;
	}
}
