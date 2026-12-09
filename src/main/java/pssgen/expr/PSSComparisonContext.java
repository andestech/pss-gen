package pssgen.expr;

import java.math.BigInteger;
import java.util.ArrayList;
import java.util.List;

import pssgen.inst.PSSInst;
import pssgen.model.PSSIntModel;
import pssgen.model.PSSModel;
import pssgen.value.PSSIntVal;
import pssgen.value.PSSVal;

/**
 * The operands of one comparison, a relational or equality operator or 'in', whose common
 * type is the type the comparison is evaluated at (PSS 3.1 Table 22). Section 8.7.1
 * converts each operand to that type: "if the propagated type is unsigned, the value shall
 * be zero-extended". So an operand of a signed type whose value is negative is another
 * number next to an unsigned operand: 8'sh80, which is -128 (Section 4.6.1), is 128 there,
 * and (int[8]) 200, which is -56, is 200.
 * <p>
 * A constraint is solved over unbounded integers, where no operand is converted to the type
 * of its context (eval). Three kinds of operand have a signed type whose conversion changes
 * the number without truncating anything: a sized signed number of a negative value, a cast
 * to a signed integer type, and a path of a signed integer type that is itself an operand
 * of the comparison, such as the int[8] field s in s == 8'hFF. The visitor builds a
 * comparison through {@link #compared} or {@link #in}, which replace these operands by the
 * nodes PSSSignedNumberExpression, PSSSignedCastExpression and PSSComparedPathExpression.
 * Their eval asks this object whether the comparison is unsigned and gives the unsigned
 * value then. An operator between the comparison and a number or a cast of these kinds is
 * evaluated at the type of the comparison too, so it is built as a
 * PSSComparedOperationExpression, whose eval gives the result in the bits of an unsigned
 * comparison: with the bit[8] x of value 5, x + 8'shFF is 4 next to a bit[8] operand. Every
 * other operand, a path inside an operator among them, keeps the value eval gives it, and
 * an expression without an operand of these kinds is built with the nodes as written.
 */
public final class PSSComparisonContext {

	/** the operands whose common type is the type of the comparison, as written */
	private final List<PSSExpression> m_operands;

	/** the collection on the right of 'in', whose element type joins the type; or null */
	private final PSSExpression m_collection;

	private PSSComparisonContext(List<PSSExpression> operands, PSSExpression collection) {
		m_operands = operands;
		m_collection = collection;
	}

	/**
	 * The operands of a relational or equality operator (Table 22: both at the larger type
	 * of the two), each as {@link #operand} builds it.
	 *
	 * The left operand of '==' and '!=' determines the expected type of the right one
	 * (Section 8.4.3, see PSSExpected).
	 *
	 * @param left     the left operand as written
	 * @param right    the right operand as written
	 * @param equality true for '==' and '!='
	 * @return the left and the right operand of the node to build
	 */
	public static PSSExpression[] compared(PSSExpression left, PSSExpression right, boolean equality) {
		PSSComparisonContext c = new PSSComparisonContext(List.of(left, right), null);
		if (equality)
			PSSExpected.attach(right, scope -> PSSExpected.typeOf(left, scope));
		return new PSSExpression[] { c.operand(left), c.operand(right) };
	}

	/**
	 * The sides of 'in', each operand as {@link #operand} builds it. Over an open range
	 * list or a value list literal the type is the common type of the left side and of
	 * every item and bound (Table 22); over any other right side, a collection, it is the
	 * larger type of the left side and the element type of the collection, and only the
	 * left side is an operand at that type. The left side determines the expected type of
	 * each item and bound of an open range list or a value list literal (Section 8.4.3, see
	 * PSSExpected).
	 *
	 * @param left  the left side as written
	 * @param right the right side as written
	 * @return the left and the right side of the node to build
	 */
	public static PSSExpression[] in(PSSExpression left, PSSExpression right) {
		List<PSSExpression> operands = new ArrayList<PSSExpression>();
		operands.add(left);
		PSSExpected.Type expected = scope -> PSSExpected.typeOf(left, scope);
		if (right.getClass() == PSSOpenRangeListExpression.class)
			PSSExpected.attach(right, expected);
		else if (right.getClass() == PSSAggregateExpression.class)
			for (PSSExpression item : ((PSSAggregateExpression) right).getList())
				PSSExpected.attach(item, expected);
		if (right.getClass() == PSSOpenRangeListExpression.class) {
			List<PSSOpenRangeValueExpression> items = ((PSSOpenRangeListExpression) right).getList();
			for (PSSOpenRangeValueExpression item : items) {
				operands.add(item.m_begin);
				if (item.m_end != null)
					operands.add(item.m_end);
			}
			PSSComparisonContext c = new PSSComparisonContext(operands, null);
			PSSOpenRangeListExpression placed = new PSSOpenRangeListExpression();
			boolean changed = false;
			for (PSSOpenRangeValueExpression item : items) {
				PSSExpression begin = c.operand(item.m_begin);
				PSSExpression end = item.m_end == null ? null : c.operand(item.m_end);
				boolean same = begin == item.m_begin && end == item.m_end;
				changed |= !same;
				placed.addOpenRangeValueExpression(same ? item : new PSSOpenRangeValueExpression(begin, end));
			}
			return new PSSExpression[] { c.operand(left), changed ? placed : right };
		}
		if (right.getClass() == PSSAggregateExpression.class) {
			List<PSSExpression> items = ((PSSAggregateExpression) right).getList();
			operands.addAll(items);
			PSSComparisonContext c = new PSSComparisonContext(operands, null);
			PSSAggregateExpression placed = new PSSAggregateExpression();
			boolean changed = false;
			for (PSSExpression item : items) {
				PSSExpression p = c.operand(item);
				changed |= p != item;
				placed.addExpression(p);
			}
			return new PSSExpression[] { c.operand(left), changed ? placed : right };
		}
		return new PSSExpression[] { new PSSComparisonContext(operands, right).operand(left), right };
	}

	/**
	 * The operand e as the node to build: a path without a part-select as a
	 * PSSComparedPathExpression, which reads a signed field by its bits under an unsigned
	 * comparison; any other operand with its signed numbers and casts placed (see
	 * {@link #place}). A path inside an operator is not replaced: the operator is evaluated
	 * on unbounded integers, as the constraint is.
	 *
	 * @param e an operand as written
	 * @return the operand to build the node with
	 */
	private PSSExpression operand(PSSExpression e) {
		if (e.getClass() == PSSRefPathExpression.class && ((PSSRefPathExpression) e).getBitSliceFrom() == null)
			return new PSSComparedPathExpression((PSSRefPathExpression) e, this);
		return place(e);
	}

	/**
	 * e with each sized signed number of a negative value and each cast to a signed integer
	 * type in it replaced by its node of this comparison, where the operand takes the type
	 * of the context of e: e itself, or an operand, at any depth, of a binary '+', '-', '*',
	 * '/', '%', '&amp;', '|' or '^', of a unary '-' or '~', or the left operand of a shift
	 * (Table 22). The operators on the way are built again around the new operand, each as
	 * a PSSComparedOperationExpression; e is returned as it is when it has no such operand.
	 * An operand of any other node is not looked into: it has a context of its own (the
	 * operand of a cast, a shift amount, a subscript, an argument, the operands of a nested
	 * comparison) or no integer type. The classes match exactly, so a node that a nested
	 * comparison has placed is not replaced again.
	 *
	 * @param e an operand as written
	 * @return the operand to build the node with
	 */
	private PSSExpression place(PSSExpression e) {
		Class<?> k = e.getClass();
		if (k == PSSPrimaryExpression.class)
			return negativeSigned(((PSSPrimaryExpression) e).m_val)
				? new PSSSignedNumberExpression(((PSSPrimaryExpression) e).m_val, this) : e;
		if (k == PSSCastExpression.class)
			return signed(((PSSCastExpression) e).m_lhs_casting_type)
				? new PSSSignedCastExpression((PSSCastExpression) e, this) : e;
		if (k == PSSUnaryMinusExpression.class) {
			PSSExpression x = place(((PSSUnaryMinusExpression) e).m_exp);
			return x == ((PSSUnaryMinusExpression) e).m_exp ? e : operation(new PSSUnaryMinusExpression(x));
		}
		if (k == PSSBitwiseNotExpression.class) {
			PSSExpression x = place(((PSSBitwiseNotExpression) e).m_exp);
			return x == ((PSSBitwiseNotExpression) e).m_exp ? e : operation(new PSSBitwiseNotExpression(x));
		}
		if (k == PSSLeftShiftExpression.class) {
			PSSLeftShiftExpression s = (PSSLeftShiftExpression) e;
			PSSExpression l = place(s.m_left);
			return l == s.m_left ? e : operation(new PSSLeftShiftExpression(l, s.m_right));
		}
		if (k == PSSRightShiftExpression.class) {
			PSSRightShiftExpression s = (PSSRightShiftExpression) e;
			PSSExpression l = place(s.m_left);
			return l == s.m_left ? e : operation(new PSSRightShiftExpression(l, s.m_right));
		}
		if (k != PSSAddExpression.class && k != PSSSubExpression.class && k != PSSMulExpression.class
				&& k != PSSDivExpression.class && k != PSSModExpression.class
				&& k != PSSBitwiseAndExpression.class && k != PSSBitwiseOrExpression.class
				&& k != PSSBitwiseXorExpression.class)
			return e;
		PSSExpression[] ops = PSSLiterals.operands(e);
		PSSExpression l = place(ops[0]);
		PSSExpression r = place(ops[1]);
		if (l == ops[0] && r == ops[1])
			return e;
		if (k == PSSAddExpression.class)
			return operation(new PSSAddExpression(l, r));
		if (k == PSSSubExpression.class)
			return operation(new PSSSubExpression(l, r));
		if (k == PSSMulExpression.class)
			return operation(new PSSMulExpression(l, r));
		if (k == PSSDivExpression.class)
			return operation(new PSSDivExpression(l, r, ((PSSDivExpression) e).m_in_constraint));
		if (k == PSSModExpression.class)
			return operation(new PSSModExpression(l, r, ((PSSModExpression) e).m_in_constraint));
		if (k == PSSBitwiseAndExpression.class)
			return operation(new PSSBitwiseAndExpression(l, r));
		if (k == PSSBitwiseOrExpression.class)
			return operation(new PSSBitwiseOrExpression(l, r));
		return operation(new PSSBitwiseXorExpression(l, r));
	}

	/** The operator o, built on a placed operand, as a node of this comparison. */
	private PSSExpression operation(PSSExpression o) {
		return new PSSComparedOperationExpression(o, this);
	}

	/**
	 * True for the value of a number that is signed and negative. Among the literals that
	 * the parser builds only a sized number with the s designator has such a value: a
	 * number without a size is not negative (PSSNumber).
	 */
	private static boolean negativeSigned(PSSVal v) {
		return v instanceof PSSIntVal && signed(v.getTypeModel()) && v.toBigInteger().signum() < 0;
	}

	/** True for a signed integer type. */
	private static boolean signed(PSSModel type) {
		return type instanceof PSSIntModel && ((PSSIntModel) type).isSigned();
	}

	/**
	 * True when the comparison is evaluated at an unsigned integer type: the common type of
	 * its operands (PSSExprType.common: the largest bit size, signed only when all are; no
	 * integer type when one of them has none), with the element type of the collection when
	 * there is one. It is decided from the declarations: no operand is evaluated.
	 *
	 * @param scope the instance the comparison is evaluated in
	 * @return true when the type is an unsigned integer type
	 */
	boolean unsigned(PSSInst scope) {
		PSSExprType t = type(scope);
		return t.isInt() && !t.isSigned();
	}

	/**
	 * The result v of an operator of this comparison as the comparison reads it: v modulo
	 * 2^N when the comparison is evaluated at an unsigned integer type of N bits, the value
	 * of the operator at that type (Table 22); else v.
	 *
	 * @param scope the instance the comparison is evaluated in
	 * @param v     the result of the operator on unbounded integers
	 * @return the result at the type of the comparison
	 */
	PSSIntVal result(PSSInst scope, PSSIntVal v) {
		PSSExprType t = type(scope);
		if (!t.isInt() || t.isSigned())
			return v;
		BigInteger n = v.toBigInteger();
		if (n.signum() >= 0 && n.bitLength() <= t.width())
			return v;
		return new PSSIntVal(n.mod(BigInteger.ONE.shiftLeft(t.width())), t.width(), false);
	}

	/** The type the comparison is evaluated at in scope; no integer type when it has none. */
	private PSSExprType type(PSSInst scope) {
		List<PSSExprType> types = new ArrayList<PSSExprType>();
		for (PSSExpression o : m_operands)
			types.add(o.selfType(scope));
		if (m_collection != null)
			types.add(PSSExprType.forModel(PSSTyped.elementType(m_collection.declaredType(scope))));
		return PSSExprType.common(types);
	}

	/**
	 * The bits of the negative value v of a signed type of width bits, as an unsigned
	 * value: the value Section 8.7.1 gives it under an unsigned propagated type of any bit
	 * size.
	 *
	 * @param v     a negative value of a signed type
	 * @param width the bit size of that type
	 * @return v + 2^width, of type bit[width]
	 */
	static PSSIntVal bits(BigInteger v, int width) {
		return new PSSIntVal(v.add(BigInteger.ONE.shiftLeft(width)), width, false);
	}
}
