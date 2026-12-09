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
		PSSExprType to = PSSExprType.forModel(t);
		return carryingUnbounded(e, evalReading(e, scope, sourceType(e.selfType(scope), to), storedBits(to)));
	}

	/**
	 * The type a source of type self is evaluated at as the source of an assignment to a
	 * target of type to (see PSSExprType.assignTo); a type that the target widens names
	 * the target as the source of its bit size (see PSSExprType.fromTarget).
	 */
	private static PSSExprType sourceType(PSSExprType self, PSSExprType to) {
		PSSExprType p = self.assignTo(to);
		return p == self ? p : p.fromTarget(to);
	}

	/** every bit of a value is read */
	static final int ALL_BITS = Integer.MAX_VALUE;

	/**
	 * The low bits of a value that a store into a target of type t keeps: the bit size of
	 * an integer type (PSS 3.1 Section 8.7.2, see PSSIntInst.convert), every bit for any
	 * other type.
	 */
	private static int storedBits(PSSExprType t) {
		return t.isInt() ? t.width() : ALL_BITS;
	}

	/**
	 * e at p, in a context that reads only the low bits bits of its value: an operand of
	 * type int that a node under e zero-extends changes no bit read when the bits that
	 * node reads do not pass the width of int (see reportZeroExtended). The count holds
	 * for this evaluation of e only.
	 *
	 * @param e     an expression
	 * @param scope the instance e is evaluated in
	 * @param p     the type e is evaluated at
	 * @param bits  the count of low bits read, or ALL_BITS
	 * @return the value
	 */
	static PSSVal evalReading(PSSExpression e, PSSInst scope, PSSExprType p, int bits) {
		if (bits == ALL_BITS)
			return e.evalAt(scope, p);
		e.m_read_bits = bits;
		try {
			return e.evalAt(scope, p);
		} finally {
			e.m_read_bits = ALL_BITS;
		}
	}

	/**
	 * The count of low bits of the value of node that the context of this evaluation
	 * reads (see evalReading). A node takes it before it evaluates anything, so that an
	 * evaluation of the node that its own operands start reads every bit.
	 */
	static int readBits(PSSExpression node) {
		int bits = node.m_read_bits;
		node.m_read_bits = ALL_BITS;
		return bits;
	}

	/**
	 * The low bits of an operand of op at p that the node reads when bits of its result
	 * are read: a bit of the result of '+', '-', '*', '&', '|' and '^' depends only on the
	 * same and lower bits of the operands, and '&' with a non-negative literal other
	 * clears every bit from the bit size of other up. An operand of any other operator is
	 * read whole.
	 */
	private static int operandBits(PSSTypedArith.Op op, int bits, PSSExpression other, PSSInst scope,
			PSSExprType p) {
		switch (op) {
			case AND:
				if (other instanceof PSSPrimaryExpression) {
					PSSVal mask = other.evalAt(scope, p);
					if (mask instanceof PSSIntVal && mask.toBigInteger().signum() >= 0)
						return Math.min(bits, mask.toBigInteger().bitLength());
				}
				return bits;
			case ADD:
			case SUB:
			case MUL:
			case OR:
			case XOR:
				return bits;
			default:
				return ALL_BITS;
		}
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
		int bits = readBits(node);
		node.m_unbounded = null;
		if (!p.isInt() || !node.selfType(scope).isInt())
			return node.eval(scope);
		int left_bits = operandBits(op, bits, right, scope, p);
		int right_bits = operandBits(op, bits, left, scope, p);
		PSSVal l = evalReading(left, scope, p, left_bits);
		BigInteger lu = unbounded(left.m_unbounded, left, scope, l, p);
		PSSVal r = evalReading(right, scope, p, right_bits);
		BigInteger ru = unbounded(right.m_unbounded, right, scope, r, p);
		PSSIntVal res;
		try {
			res = PSSTypedArith.apply(op, l, r, p);
		} catch (PSSException e) {
			if (node instanceof PSSDivExpression)
				throw PSSDivExpression.zeroDivisor(e, ((PSSDivExpression) node).m_in_constraint, right, scope);
			if (node instanceof PSSModExpression)
				throw PSSDivExpression.zeroDivisor(e, ((PSSModExpression) node).m_in_constraint, right, scope);
			throw e;
		}
		Supplier<String> text = () -> PSSExpression.writtenText(node);
		reportZeroExtended(scope, text, left, l, p, left_bits);
		reportZeroExtended(scope, text, right, r, p, right_bits);
		BigInteger exact = exact(op, l, r);
		reportWrap(scope, text, exact, res, p);
		boolean wraps = !p.isSigned() && exact != null && !exact.equals(res.toBigInteger());
		node.m_unbounded = lu == null && ru == null && !(wraps && warns(scope)) ? null
				: differing(unboundedOf(op, lu == null ? l.toBigInteger() : lu, ru == null ? r.toBigInteger() : ru), res);
		return res;
	}

	/**
	 * a op b on integers of unlimited size, '&', '|' and '^' on their two's complement
	 * forms; null for a divisor 0 of '/' or '%'.
	 */
	private static BigInteger unboundedOf(PSSTypedArith.Op op, BigInteger a, BigInteger b) {
		switch (op) {
			case ADD:
				return a.add(b);
			case SUB:
				return a.subtract(b);
			case MUL:
				return a.multiply(b);
			case AND:
				return a.and(b);
			case OR:
				return a.or(b);
			case XOR:
				return a.xor(b);
			default:
				if (b.signum() == 0)
					return null;
				return op == PSSTypedArith.Op.DIV ? a.divide(b) : a.remainder(b);
		}
	}

	/** True when -warn_int_overflow asks for the warnings of the run of scope. */
	static boolean warns(PSSInst scope) {
		PSSRun run = scope == null ? null : scope.runOrNull();
		return run != null && run.warnsIntOverflow();
	}

	/**
	 * Reports, with -warn_int_overflow, an operand of type int whose negative value is
	 * zero-extended to an unsigned type p wider than int, as PSS 3.1 Section 8.7.1
	 * converts a signed operand under an unsigned type: an operand of a wider signed type
	 * would be extended from more bits, so the value at p depends on the width of int
	 * (see PSSRun.intOverflow). The two extensions differ only from the width of int up,
	 * so an operand of which the node reads no bit there is not reported.
	 *
	 * @param scope   the instance the node is evaluated in
	 * @param node    the node as written
	 * @param operand the operand
	 * @param at      the value of the operand at p
	 * @param p       the type the operand is evaluated at
	 * @param bits    the count of low bits of the operand the node reads (see operandBits)
	 */
	static void reportZeroExtended(PSSInst scope, Supplier<String> node, PSSExpression operand, PSSVal at,
			PSSExprType p, int bits) {
		if (convertedFromOwnType(operand))
			reportZeroExtended(scope, node, () -> PSSExpression.writtenText(operand), () -> operand.selfType(scope),
					at, p, bits);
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
	 * As reportZeroExtended(scope, node, operand, at, p, bits), for an operand given by its
	 * text and its type.
	 */
	static void reportZeroExtended(PSSInst scope, Supplier<String> node, Supplier<String> operand,
			Supplier<PSSExprType> from, PSSVal at, PSSExprType p, int bits) {
		if (bits <= PSSIntModel.INT_SIZE)
			return;
		PSSRun run = zeroExtendsNegativeInt(scope, from, at, p);
		if (run == null)
			return;
		BigInteger v = at.toBigInteger();
		String subject = "'" + operand.get() + "' of '" + node.get() + "'";
		run.intOverflow("zero-extend " + subject, subject + " is the int[" + PSSIntModel.INT_SIZE + "] value "
				+ PSSTypedArith.wrap(v, from.get()) + ", zero-extended to bit[" + p.width() + "] as " + v);
	}

	/**
	 * The run to report to when -warn_int_overflow asks for the warnings and at is the
	 * value of an operand of type int, of the type from, that is negative and
	 * zero-extended to an unsigned type p wider than int (PSS 3.1 Section 8.7.1); else
	 * null.
	 */
	private static PSSRun zeroExtendsNegativeInt(PSSInst scope, Supplier<PSSExprType> from, PSSVal at,
			PSSExprType p) {
		if (!p.isInt() || p.isSigned() || p.width() <= PSSIntModel.INT_SIZE || !(at instanceof PSSIntVal)
				|| !at.toBigInteger().testBit(PSSIntModel.INT_SIZE - 1))
			return null;
		PSSRun run = scope == null ? null : scope.runOrNull();
		if (run == null || !run.warnsIntOverflow())
			return null;
		PSSExprType t = from.get();
		return t.isInt() && t.isSigned() && t.width() == PSSIntModel.INT_SIZE ? run : null;
	}

	/**
	 * With -warn_int_overflow, the value an operand of a node at an unsigned type p would
	 * have on integers of unlimited size, each operand of a signed type taken at its own
	 * value: a negative one is not converted to p (PSS 3.1 Section 8.7.1), nor is a result
	 * that leaves the range of p wrapped to it; null when that is at, the value the
	 * operand has. A store that keeps it keeps what the expression means and is not
	 * reported (see PSSIntVal.withUnbounded). The operator nodes that record it for their
	 * result are those of arith and shift, the unary '-' and '~', and the conditional
	 * operator; the operand of a signed type converted to p is one whose value at p is
	 * its value at its own type converted (see convertedFromOwnType).
	 *
	 * @param recorded the value the operand recorded right after its evaluation (see
	 *                 PSSExpression.m_unbounded)
	 * @param operand  the operand
	 * @param scope    the instance the operand is evaluated in
	 * @param at       the value of the operand at p
	 * @param p        the type the operand is evaluated at
	 * @return the value, or null
	 */
	static BigInteger unbounded(BigInteger recorded, PSSExpression operand, PSSInst scope, PSSVal at,
			PSSExprType p) {
		if (recorded != null)
			return recorded;
		if (!p.isInt() || p.isSigned() || !(at instanceof PSSIntVal) || at.toBigInteger().signum() <= 0
				|| !convertedFromOwnType(operand) || !warns(scope))
			return null;
		PSSExprType t = operand.selfType(scope);
		return t.isInt() && t.isSigned() ? differing(PSSTypedArith.wrap(at.toBigInteger(), t), at) : null;
	}

	/** v, unless it is res, the value of the node: what a node records (see unbounded). */
	static BigInteger differing(BigInteger v, PSSVal res) {
		return v == null || v.equals(res.toBigInteger()) ? null : v;
	}

	/**
	 * val, the value e gave, carrying the value of e on integers of unlimited size (see
	 * unbounded) for the store it is given to (see PSSIntVal.withUnbounded).
	 */
	private static PSSVal carryingUnbounded(PSSExpression e, PSSVal val) {
		BigInteger u = e.m_unbounded;
		return u == null || !(val instanceof PSSIntVal) ? val : ((PSSIntVal) val).withUnbounded(u);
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
	 * value; a node at any other width is not reported. A p that names the target it takes
	 * its width from (see PSSExprType.fromTarget) names that target in the report.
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
		String from = p.target() == null ? "" : " (the width of its " + p.target() + " target)";
		run.intOverflow("operator " + node + from, node + from + " wraps the value " + exact + " to " + res.toBigInteger());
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
		int bits = readBits(node);
		node.m_unbounded = null;
		if (!p.isInt() || !node.selfType(scope).isInt())
			return node.eval(scope);
		// a bit of x << n is a lower bit of x; a bit of x >> n is a higher one
		int left_bits = to_left ? bits : ALL_BITS;
		PSSVal l = evalReading(left, scope, p, left_bits);
		BigInteger lu = unbounded(left.m_unbounded, left, scope, l, p);
		PSSVal amount = value(right, scope);
		BigInteger n = amount instanceof PSSIntVal ? amount.toBigInteger() : BigInteger.valueOf(amount.toInt());
		Supplier<String> text = () -> PSSExpression.writtenText(node);
		reportZeroExtended(scope, text, left, l, p, to_left ? shiftedOut(left_bits, n) : left_bits);
		PSSIntVal res = to_left ? PSSTypedArith.shiftLeft(l, n, p) : PSSTypedArith.shiftRight(l, n, p);
		if (to_left)
			reportShiftLeft(scope, text, l, n, res, p);
		node.m_unbounded = unboundedShift(scope, l, lu, n, to_left, res, p);
		return res;
	}

	/**
	 * The value of v << n or v >> n on integers of unlimited size (see unbounded), lu
	 * being that of v; null when there is none to record: v has none and a left shift
	 * keeps the result within p, the amount is negative or past MAX_SHOWN_SHIFT.
	 */
	private static BigInteger unboundedShift(PSSInst scope, PSSVal v, BigInteger lu, BigInteger n, boolean to_left,
			PSSIntVal res, PSSExprType p) {
		if (n.signum() < 0 || n.compareTo(BigInteger.valueOf(MAX_SHOWN_SHIFT)) > 0)
			return null;
		if (lu == null) {
			if (!to_left || p.isSigned() || !warns(scope))
				return null;
			return differing(v.toBigInteger().shiftLeft(n.intValue()), res);
		}
		return differing(to_left ? lu.shiftLeft(n.intValue()) : lu.shiftRight(n.intValue()), res);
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

	/**
	 * The low bits of x that x << n puts into the low bits of the result, bits of them:
	 * bit i of the result is bit i - n of x.
	 */
	private static int shiftedOut(int bits, BigInteger n) {
		if (bits == ALL_BITS || n.signum() <= 0)
			return bits;
		return n.compareTo(BigInteger.valueOf(bits)) >= 0 ? 0 : bits - n.intValue();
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
		reportZeroExtended(scope, text, left, l, p, ALL_BITS);
		reportZeroExtended(scope, text, right, r, p, ALL_BITS);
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
		return carryingUnbounded(e, evalReading(e, scope, sourceType(e.selfType(scope), part), storedBits(part)));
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
	 * @param x     the type of x, which the store of the result keeps the bits of
	 * @return the value
	 */
	public static PSSVal compoundOperand(String op, PSSExpression e, PSSInst scope, PSSExprType p,
			PSSExprType x) {
		if (op.equals("<<=") || op.equals(">>="))
			return value(e, scope);
		return carryingUnbounded(e, evalReading(e, scope, p, compoundBits(op, x)));
	}

	/**
	 * The low bits of an operand of x op= e that the store into x reads: the bits of x
	 * for '+=', '-=', '&=' and '|=' (see operandBits), every bit for any other operator.
	 */
	private static int compoundBits(String op, PSSExprType x) {
		switch (op) {
			case "+=":
			case "-=":
			case "&=":
			case "|=":
				return storedBits(x);
			default:
				return ALL_BITS;
		}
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
			int bits = compoundBits(op, left_type);
			reportZeroExtended(scope, text, x, () -> left_type, l, p, bits);
			if (!op.equals("<<=") && !op.equals(">>="))
				reportZeroExtended(scope, text, e, right, p, bits);
		}
		PSSIntVal res;
		switch (op) {
			case "+=":
				res = PSSTypedArith.apply(PSSTypedArith.Op.ADD, l, right, p);
				if (scope != null)
					reportWrap(scope, text, exact(PSSTypedArith.Op.ADD, l, right), res, p);
				return recordCompound(PSSTypedArith.Op.ADD, l, left_type, right, e, res, scope, p);
			case "-=":
				res = PSSTypedArith.apply(PSSTypedArith.Op.SUB, l, right, p);
				if (scope != null)
					reportWrap(scope, text, exact(PSSTypedArith.Op.SUB, l, right), res, p);
				return recordCompound(PSSTypedArith.Op.SUB, l, left_type, right, e, res, scope, p);
			case "&=":
				res = PSSTypedArith.apply(PSSTypedArith.Op.AND, l, right, p);
				return recordCompound(PSSTypedArith.Op.AND, l, left_type, right, e, res, scope, p);
			case "|=":
				res = PSSTypedArith.apply(PSSTypedArith.Op.OR, l, right, p);
				return recordCompound(PSSTypedArith.Op.OR, l, left_type, right, e, res, scope, p);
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
	 * res, the result l op right of a compound assignment, carrying its value on integers
	 * of unlimited size (see unbounded) for its store into x: x at its own value when it
	 * is of a signed type and p is not, e at the value right carries (see
	 * compoundOperand). Nothing is carried when scope is null.
	 */
	private static PSSIntVal recordCompound(PSSTypedArith.Op op, PSSVal l, PSSExprType left_type, PSSVal right,
			PSSExpression e, PSSIntVal res, PSSInst scope, PSSExprType p) {
		PSSRun run = scope == null ? null : scope.runOrNull();
		if (run == null || !run.warnsIntOverflow())
			return res;
		BigInteger ru = right instanceof PSSIntVal ? ((PSSIntVal) right).unbounded() : null;
		if (ru == null && e != null)
			ru = unbounded(null, e, scope, right, p);
		BigInteger lu = left_type.isInt() && left_type.isSigned() && !p.isSigned()
				? differing(PSSTypedArith.wrap(l.toBigInteger(), left_type), l) : null;
		BigInteger exact = exact(op, l, right);
		boolean wraps = !p.isSigned() && exact != null && !exact.equals(res.toBigInteger());
		if (lu == null && ru == null && !wraps)
			return res;
		BigInteger u = differing(unboundedOf(op, lu == null ? l.toBigInteger() : lu,
				ru == null ? right.toBigInteger() : ru), res);
		return u == null ? res : res.withUnbounded(u);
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
