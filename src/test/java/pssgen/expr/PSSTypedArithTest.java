package pssgen.expr;

import static org.junit.jupiter.api.Assertions.*;

import java.math.BigInteger;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BiFunction;

import org.junit.jupiter.api.Test;

import pssgen.inst.PSSInst;
import pssgen.inst.PSSIntInst;
import pssgen.model.PSSIntModel;
import pssgen.util.PSSException;
import pssgen.value.PSSBoolVal;
import pssgen.value.PSSIntVal;
import pssgen.value.PSSVal;

/**
 * The integer operators at a type of PSS 3.1 Section 8.7.1: the operands are values of the
 * type, the result is wrapped to it (its low bits, two's complement when signed), at 4, 8,
 * 64, 65 and 128 bits, signed and unsigned; the shift amounts 0, width - 1, width, 2^32
 * and negative; and the order in which an operator node evaluates its operands. Each
 * expected value is the closed form of the operation at w bits.
 */
class PSSTypedArithTest {

	private static final int[] WIDTHS = { 4, 8, 64, 65, 128 };

	private static BigInteger big(long v) {
		return BigInteger.valueOf(v);
	}

	private static BigInteger pow2(int n) {
		return BigInteger.ONE.shiftLeft(n);
	}

	private static PSSIntVal val(BigInteger v) {
		return new PSSIntVal(v);
	}

	private static PSSIntVal val(long v) {
		return new PSSIntVal(big(v));
	}

	private static PSSExprType t(int w, boolean signed) {
		return PSSExprType.of(w, signed);
	}

	/** The result has the value and the model of p. */
	private static void assertAt(BigInteger expected, PSSVal res, PSSExprType p, String what) {
		assertEquals(expected, res.toBigInteger(), what + " at " + p);
		assertTrue(res instanceof PSSIntVal, what);
		assertEquals(p, PSSExprType.forModel(res.getTypeModel()), what + " model");
	}

	@Test
	void wrapKeepsTheLowBitsReadAsTwosComplementWhenSigned() {
		assertEquals(big(-4), PSSTypedArith.wrap(big(12), t(4, true)));
		assertEquals(big(12), PSSTypedArith.wrap(big(-4), t(4, false)));
		assertEquals(big(-56), PSSTypedArith.wrap(big(200), t(8, true)));
		assertEquals(big(7), PSSTypedArith.wrap(big(7), t(4, true)));
		assertEquals(pow2(65).subtract(BigInteger.ONE), PSSTypedArith.wrap(big(-1), t(65, false)));
		assertEquals(pow2(64).negate(), PSSTypedArith.wrap(pow2(64), t(65, true)));
		assertEquals(BigInteger.ZERO, PSSTypedArith.wrap(pow2(65), t(65, true)));
		assertThrows(IllegalArgumentException.class, () -> PSSTypedArith.wrap(BigInteger.ONE, PSSExprType.BOOL));
		assertThrows(IllegalArgumentException.class, () -> PSSTypedArith.wrap(BigInteger.ONE, PSSExprType.NONE));
	}

	/**
	 * PSS 3.1 Section 8.7.1, from the bits of the operand's own type: a signed operand is
	 * sign-extended under a signed propagated type and zero-extended under an unsigned
	 * one; an unsigned operand is zero-extended under either, so its value is kept; a
	 * narrower propagated type keeps the low bits.
	 */
	@Test
	void extendSignExtendsToSignedAndZeroExtendsToUnsigned() {
		assertAt(big(12), PSSTypedArith.extend(big(-4), t(4, true), t(8, false)), t(8, false), "int[4] -4 to bit[8]");
		assertAt(big(-4), PSSTypedArith.extend(big(-4), t(4, true), t(8, true)), t(8, true), "int[4] -4 to int[8]");
		assertAt(big(12), PSSTypedArith.extend(big(12), t(4, false), t(8, true)), t(8, true), "bit[4] 12 to int[8]");
		assertAt(big(12), PSSTypedArith.extend(big(12), t(4, false), t(8, false)), t(8, false), "bit[4] 12 to bit[8]");
		assertAt(big(8), PSSTypedArith.extend(big(-56), t(8, true), t(4, false)), t(4, false), "int[8] -56 to bit[4]");
		assertAt(big(-8), PSSTypedArith.extend(big(-56), t(8, true), t(4, true)), t(4, true), "int[8] -56 to int[4]");
		assertAt(pow2(65).subtract(BigInteger.ONE), PSSTypedArith.extend(big(-1), t(65, true), t(65, false)), t(65, false),
			"int -1 to bit[65]");
		assertAt(pow2(65).subtract(BigInteger.ONE), PSSTypedArith.extend(big(-1), t(65, true), t(128, false)),
			t(128, false), "int -1 to bit[128]");
		assertThrows(IllegalArgumentException.class, () -> PSSTypedArith.extend(big(1), PSSExprType.NONE, t(8, false)));
		assertThrows(IllegalArgumentException.class, () -> PSSTypedArith.extend(big(1), t(8, false), PSSExprType.BOOL));
	}

	/** An operator applied at every width and signedness, with the closed form of its result. */
	private static void eachWidth(PSSTypedArith.Op op, long l, long r, BiFunction<Integer, Boolean, BigInteger> expected) {
		eachWidth(op, big(l), big(r), expected);
	}

	private static void eachWidth(PSSTypedArith.Op op, BigInteger l, BigInteger r,
			BiFunction<Integer, Boolean, BigInteger> expected) {
		for (int w : WIDTHS) {
			for (boolean s : new boolean[] { false, true }) {
				PSSExprType p = t(w, s);
				assertAt(expected.apply(w, s), PSSTypedArith.apply(op, val(l), val(r), p), p, op + " " + l + ", " + r);
			}
		}
	}

	@Test
	void addWrapsTheLargestSignedValuePlusOne() {
		// (2^(w-1) - 1) + 1 = 2^(w-1): bit[w] keeps it, int[w] reads it as -2^(w-1)
		for (int w : WIDTHS) {
			BigInteger max = pow2(w - 1).subtract(BigInteger.ONE);
			assertAt(pow2(w - 1), PSSTypedArith.apply(PSSTypedArith.Op.ADD, val(max), val(1), t(w, false)), t(w, false), "add");
			assertAt(pow2(w - 1).negate(), PSSTypedArith.apply(PSSTypedArith.Op.ADD, val(max), val(1), t(w, true)), t(w, true),
				"add");
		}
	}

	@Test
	void subBelowZeroWraps() {
		// 0 - 1 = -1: 2^w - 1 unsigned
		eachWidth(PSSTypedArith.Op.SUB, 0, 1, (w, s) -> s ? big(-1) : pow2(w).subtract(BigInteger.ONE));
		// 5 - 10 = -5: 2^w - 5 unsigned
		eachWidth(PSSTypedArith.Op.SUB, 5, 10, (w, s) -> s ? big(-5) : pow2(w).subtract(big(5)));
	}

	@Test
	void mulWrapsAtTheWidth() {
		// 3 * 5 = 15: int[4] reads 1111 as -1
		eachWidth(PSSTypedArith.Op.MUL, 3, 5, (w, s) -> s && w == 4 ? big(-1) : big(15));
		// 2^(w-1) * 2 = 2^w: no low bits are left
		for (int w : WIDTHS) {
			for (boolean s : new boolean[] { false, true })
				assertAt(BigInteger.ZERO, PSSTypedArith.apply(PSSTypedArith.Op.MUL, val(pow2(w - 1)), val(2), t(w, s)), t(w, s),
					"mul");
		}
		// 2^32 * 2^32 = 2^64: int[65] reads it as -2^64
		assertAt(pow2(64).negate(), PSSTypedArith.apply(PSSTypedArith.Op.MUL, val(pow2(32)), val(pow2(32)), t(65, true)),
			t(65, true), "mul_big");
	}

	@Test
	void divAndModTruncateTowardZeroOnTheConvertedOperands() {
		// -6 / 4: signed -1; unsigned (2^w - 6) / 4 = 2^(w-2) - 2, as 2^w - 6 = 4 (2^(w-2) - 2) + 2
		eachWidth(PSSTypedArith.Op.DIV, -6, 4, (w, s) -> s ? big(-1) : pow2(w - 2).subtract(big(2)));
		// -7 % 4: signed -3 (the sign of the left operand); unsigned (2^w - 7) % 4 = 1, as
		// 2^w % 4 = 0
		eachWidth(PSSTypedArith.Op.MOD, -7, 4, (w, s) -> s ? big(-3) : big(1));
	}

	/**
	 * PSS 3.1 Section 8.5.1: a division truncates toward zero, and a remainder has the
	 * sign of the left operand, for each pair of signs; the smallest value divided by -1
	 * is 2^(w-1), which wraps to the smallest value, and its remainder is 0.
	 */
	@Test
	void signedDivisionAndModulusForEachPairOfSigns() {
		long[][] cells = { { 7, 2, 3, 1 }, { -7, 2, -3, -1 }, { 7, -2, -3, 1 }, { -7, -2, 3, -1 } };
		for (int w : new int[] { 4, 65 }) {
			PSSExprType p = t(w, true);
			for (long[] c : cells) {
				String what = c[0] + ", " + c[1];
				assertAt(big(c[2]), PSSTypedArith.apply(PSSTypedArith.Op.DIV, val(c[0]), val(c[1]), p), p, "div " + what);
				assertAt(big(c[3]), PSSTypedArith.apply(PSSTypedArith.Op.MOD, val(c[0]), val(c[1]), p), p, "mod " + what);
			}
			BigInteger min = pow2(w - 1).negate();
			assertAt(min, PSSTypedArith.apply(PSSTypedArith.Op.DIV, val(min), val(-1), p), p, "min / -1");
			assertAt(BigInteger.ZERO, PSSTypedArith.apply(PSSTypedArith.Op.MOD, val(min), val(-1), p), p, "min % -1");
		}
	}

	@Test
	void divisionAndModulusByZeroAreErrors() {
		PSSException d = assertThrows(PSSException.class,
			() -> PSSTypedArith.apply(PSSTypedArith.Op.DIV, val(5), val(0), t(8, false)));
		assertTrue(d.getMessage().contains("division by zero: 5 / 0"), d.getMessage());
		PSSException m = assertThrows(PSSException.class,
			() -> PSSTypedArith.apply(PSSTypedArith.Op.MOD, val(-1), val(0), t(8, false)));
		assertTrue(m.getMessage().contains("modulus by zero: 255 % 0"), m.getMessage());
		// a right operand that wraps to zero is a zero divisor
		assertThrows(PSSException.class, () -> PSSTypedArith.apply(PSSTypedArith.Op.DIV, val(5), val(16), t(4, false)));
	}

	@Test
	void bitwiseOperatorsWorkOnTheConvertedBits() {
		// -1 & -2 = ...1110
		eachWidth(PSSTypedArith.Op.AND, -1, -2, (w, s) -> s ? big(-2) : pow2(w).subtract(big(2)));
		// 2^(w-1) | 1 sets the sign bit
		for (int w : WIDTHS) {
			assertAt(pow2(w - 1).add(BigInteger.ONE), PSSTypedArith.apply(PSSTypedArith.Op.OR, val(pow2(w - 1)), val(1),
				t(w, false)), t(w, false), "or");
			assertAt(pow2(w - 1).negate().add(BigInteger.ONE), PSSTypedArith.apply(PSSTypedArith.Op.OR, val(pow2(w - 1)),
				val(1), t(w, true)), t(w, true), "or");
		}
		// -1 ^ 1 = ...1110
		eachWidth(PSSTypedArith.Op.XOR, -1, 1, (w, s) -> s ? big(-2) : pow2(w).subtract(big(2)));
		// the high bits beyond the width do not reach the result: (2^w + 3) & 1 = 1
		for (int w : WIDTHS)
			assertAt(BigInteger.ONE, PSSTypedArith.apply(PSSTypedArith.Op.AND, val(pow2(w).add(big(3))), val(1), t(w, false)),
				t(w, false), "and");
	}

	@Test
	void negateAndNotWrap() {
		for (int w : WIDTHS) {
			assertAt(pow2(w).subtract(BigInteger.ONE), PSSTypedArith.negate(val(1), t(w, false)), t(w, false), "-1");
			assertAt(big(-1), PSSTypedArith.negate(val(1), t(w, true)), t(w, true), "-1");
			// the smallest signed value is its own negation
			assertAt(pow2(w - 1).negate(), PSSTypedArith.negate(val(pow2(w - 1)), t(w, true)), t(w, true), "-min");
			assertAt(pow2(w).subtract(BigInteger.ONE), PSSTypedArith.not(val(0), t(w, false)), t(w, false), "~0");
			assertAt(big(-1), PSSTypedArith.not(val(0), t(w, true)), t(w, true), "~0");
			assertAt(BigInteger.ZERO, PSSTypedArith.not(val(-1), t(w, false)), t(w, false), "~-1");
		}
		assertAt(big(5), PSSTypedArith.not(val(10), t(4, false)), t(4, false), "~1010");
	}

	@Test
	void shiftLeftAtEveryAmount() {
		for (int w : WIDTHS) {
			for (boolean s : new boolean[] { false, true }) {
				PSSExprType p = t(w, s);
				assertAt(BigInteger.ONE, PSSTypedArith.shiftLeft(val(1), big(0), p), p, "1 << 0");
				assertAt(s ? pow2(w - 1).negate() : pow2(w - 1), PSSTypedArith.shiftLeft(val(1), big(w - 1), p), p, "1 << w-1");
				assertAt(BigInteger.ZERO, PSSTypedArith.shiftLeft(val(1), big(w), p), p, "1 << w");
				assertAt(BigInteger.ZERO, PSSTypedArith.shiftLeft(val(1), pow2(32), p), p, "1 << 2^32");
				assertThrows(PSSException.class, () -> PSSTypedArith.shiftLeft(val(1), big(-1), p));
			}
		}
		// 1 << 64 at int[65], the type of an unsized number, is -2^64
		assertAt(pow2(64).negate(), PSSTypedArith.shiftLeft(val(1), big(64), PSSExprType.INT65), PSSExprType.INT65, "1 << 64");
	}

	@Test
	void shiftRightIsArithmeticForASignedType() {
		for (int w : WIDTHS) {
			PSSExprType u = t(w, false);
			PSSExprType s = t(w, true);
			BigInteger ones = pow2(w).subtract(BigInteger.ONE);
			assertAt(ones, PSSTypedArith.shiftRight(val(-1), big(0), u), u, "-1 >> 0");
			assertAt(big(-1), PSSTypedArith.shiftRight(val(-1), big(0), s), s, "-1 >> 0");
			assertAt(BigInteger.ONE, PSSTypedArith.shiftRight(val(-1), big(w - 1), u), u, "-1 >> w-1");
			assertAt(big(-1), PSSTypedArith.shiftRight(val(-1), big(w - 1), s), s, "-1 >> w-1");
			assertAt(BigInteger.ZERO, PSSTypedArith.shiftRight(val(-1), big(w), u), u, "-1 >> w");
			assertAt(big(-1), PSSTypedArith.shiftRight(val(-1), big(w), s), s, "-1 >> w");
			assertAt(BigInteger.ZERO, PSSTypedArith.shiftRight(val(-1), pow2(32), u), u, "-1 >> 2^32");
			assertAt(big(-1), PSSTypedArith.shiftRight(val(-1), pow2(32), s), s, "-1 >> 2^32");
			assertAt(BigInteger.ZERO, PSSTypedArith.shiftRight(val(1), pow2(32), s), s, "1 >> 2^32");
			assertThrows(PSSException.class, () -> PSSTypedArith.shiftRight(val(4), big(-1), u));
			assertThrows(PSSException.class, () -> PSSTypedArith.shiftRight(val(4), big(-1), s));
		}
	}

	@Test
	void aNegativeShiftAmountIsTheErrorOfEval() {
		PSSException e = assertThrows(PSSException.class, () -> PSSTypedArith.shiftLeft(val(1), big(-1), t(8, false)));
		assertTrue(e.getMessage().contains("shift operand should not be negative value: -1"), e.getMessage());
	}

	@Test
	void compareUsesTheValuesAtTheType() {
		for (int w : WIDTHS) {
			BigInteger ones = pow2(w).subtract(BigInteger.ONE);
			PSSExprType u = t(w, false);
			PSSExprType s = t(w, true);
			// -1 is 2^w - 1 at bit[w] and at int[w] alike
			assertEquals(PSSBoolVal.TRUE, PSSTypedArith.compare(PSSTypedArith.Rel.EQ, val(-1), val(ones), u));
			assertEquals(PSSBoolVal.TRUE, PSSTypedArith.compare(PSSTypedArith.Rel.EQ, val(-1), val(ones), s));
			assertEquals(PSSBoolVal.FALSE, PSSTypedArith.compare(PSSTypedArith.Rel.NE, val(-1), val(ones), s));
			// one bit more keeps them apart
			assertEquals(PSSBoolVal.FALSE, PSSTypedArith.compare(PSSTypedArith.Rel.EQ, val(-1), val(ones), t(w + 1, true)));
			assertEquals(PSSBoolVal.TRUE, PSSTypedArith.compare(PSSTypedArith.Rel.NE, val(-1), val(ones), t(w + 1, true)));
			// -1 < 0 only when signed
			assertEquals(PSSBoolVal.FALSE, PSSTypedArith.compare(PSSTypedArith.Rel.LT, val(-1), val(0), u));
			assertEquals(PSSBoolVal.TRUE, PSSTypedArith.compare(PSSTypedArith.Rel.LT, val(-1), val(0), s));
			assertEquals(PSSBoolVal.TRUE, PSSTypedArith.compare(PSSTypedArith.Rel.GT, val(-1), val(0), u));
			assertEquals(PSSBoolVal.FALSE, PSSTypedArith.compare(PSSTypedArith.Rel.GT, val(-1), val(0), s));
			assertEquals(PSSBoolVal.TRUE, PSSTypedArith.compare(PSSTypedArith.Rel.GE, val(-1), val(0), u));
			assertEquals(PSSBoolVal.FALSE, PSSTypedArith.compare(PSSTypedArith.Rel.GE, val(-1), val(0), s));
			assertEquals(PSSBoolVal.FALSE, PSSTypedArith.compare(PSSTypedArith.Rel.LE, val(-1), val(0), u));
			assertEquals(PSSBoolVal.TRUE, PSSTypedArith.compare(PSSTypedArith.Rel.LE, val(-1), val(0), s));
			assertEquals(PSSBoolVal.TRUE, PSSTypedArith.compare(PSSTypedArith.Rel.LE, val(3), val(3), s));
			assertEquals(PSSBoolVal.TRUE, PSSTypedArith.compare(PSSTypedArith.Rel.GE, val(3), val(3), u));
			assertEquals(PSSBoolVal.FALSE, PSSTypedArith.compare(PSSTypedArith.Rel.LT, val(3), val(3), u));
			assertEquals(PSSBoolVal.FALSE, PSSTypedArith.compare(PSSTypedArith.Rel.GT, val(3), val(3), s));
		}
	}

	// --- the order in which a node evaluates its operands

	/** A leaf of a type that records each evaluation. */
	private static final class Leaf extends PSSExpression {
		private final String m_name;
		private final long m_val;
		private final PSSExprType m_type;
		private final List<String> m_log;

		Leaf(String name, long val, PSSExprType type, List<String> log) {
			m_name = name;
			m_val = val;
			m_type = type;
			m_log = log;
		}

		@Override
		public PSSExprType selfType(PSSInst scope) {
			return m_type;
		}

		@Override
		public PSSVal eval(PSSInst var) {
			m_log.add(m_name + ".eval");
			return new PSSIntVal(big(m_val), model());
		}

		/** The model of the value: that of the type, int for a leaf of no integer type. */
		private PSSIntModel model() {
			return m_type.isInt() ? m_type.model() : PSSExprType.INT65.model();
		}

		@Override
		public PSSVal evalAt(PSSInst scope, PSSExprType p) {
			m_log.add(m_name);
			return PSSTyped.convert(new PSSIntVal(big(m_val), model()), m_type, p);
		}
	}

	/**
	 * An operand that eval of a cast casts (its first field is an integer field) but
	 * whose type is the given one; it logs each evaluation.
	 */
	private static final class CastOperand extends PSSExpression {
		private final PSSExprType m_type;
		private final PSSVal m_val;
		private final List<String> m_log;

		CastOperand(PSSExprType type, PSSVal val, List<String> log) {
			m_type = type;
			m_val = val;
			m_log = log;
		}

		@Override
		public PSSExprType selfType(PSSInst scope) {
			return m_type;
		}

		@Override
		public ArrayList<PSSInst> getInsts(PSSInst var) {
			ArrayList<PSSInst> res = new ArrayList<PSSInst>();
			res.add(new PSSIntInst("x", false, 8, false));
			return res;
		}

		@Override
		public PSSVal eval(PSSInst var) {
			m_log.add("eval");
			return m_val;
		}

		@Override
		public PSSVal evalAt(PSSInst scope, PSSExprType p) {
			m_log.add("evalAt");
			return m_val;
		}
	}

	/**
	 * PSS 3.1 Section 7.12.1: a cast of an operand that is not of an integer type takes
	 * the value eval of the cast gives as a value of the casting type, truncated to it,
	 * and evaluates the operand once, by eval: 12 is -4 at int[4], then -4 at int[8] and
	 * 12 at bit[8]; true is 1 at int[2].
	 */
	@Test
	void aCastOfAnOperandOfNoIntegerTypeEvaluatesItOnceByEval() {
		List<String> log = new ArrayList<String>();
		PSSExpression none = new PSSCastExpression(t(4, true).model(),
			new CastOperand(PSSExprType.NONE, new PSSIntVal(big(12)), log), "", "");
		assertEquals(t(4, true), none.selfType(null));
		assertEquals(big(-4), PSSTyped.value(none, null).toBigInteger());
		assertEquals(List.of("eval"), log);
		log.clear();
		assertEquals(big(-4), none.evalAt(null, t(8, true)).toBigInteger());
		assertEquals(big(12), none.evalAt(null, t(8, false)).toBigInteger());
		assertEquals(List.of("eval", "eval"), log);
		log.clear();
		PSSExpression bool = new PSSCastExpression(t(2, true).model(),
			new CastOperand(PSSExprType.BOOL, PSSBoolVal.TRUE, log), "", "");
		assertEquals(big(1), PSSTyped.value(bool, null).toBigInteger());
		assertEquals(List.of("eval"), log);
	}

	private interface Binary {
		PSSExpression of(PSSExpression l, PSSExpression r);
	}

	/**
	 * Each arithmetic, bitwise, shift, relational and equality node evaluates its left
	 * operand, then its right operand, once each, by evalAt. The logical nodes and 'in'
	 * have their own tests.
	 */
	@Test
	void eachArithmeticShiftAndComparisonNodeEvaluatesTheLeftOperandFirst() {
		List<Binary> nodes = List.of(PSSAddExpression::new, PSSSubExpression::new, PSSMulExpression::new,
			PSSDivExpression::new, PSSModExpression::new, PSSBitwiseAndExpression::new, PSSBitwiseOrExpression::new,
			PSSBitwiseXorExpression::new, PSSLeftShiftExpression::new, PSSRightShiftExpression::new,
			PSSLessThanExpression::new, PSSLessEqualExpression::new, PSSGreaterThanExpression::new,
			PSSGreaterEqualExpression::new, PSSEqualExpression::new, PSSNotEqualExpression::new);
		for (Binary b : nodes) {
			List<String> log = new ArrayList<String>();
			PSSExpression node = b.of(new Leaf("L", 6, t(8, false), log), new Leaf("R", 2, t(4, false), log));
			node.evalAt(null, node.selfType(null).isInt() ? node.selfType(null) : PSSExprType.NONE);
			assertEquals(List.of("L", "R"), log, node.getClass().getSimpleName());
		}
	}

	/**
	 * 'in' over a range list or a value list literal evaluates the left side, then each
	 * item and bound in order, once each, by evalAt. An item that is not of an integer
	 * type is known before any operand is evaluated: the node is eval, and no operand is
	 * evaluated by evalAt.
	 */
	@Test
	void inEvaluatesTheLeftSideThenTheItemsInOrder() {
		List<String> log = new ArrayList<String>();
		PSSOpenRangeListExpression ranges = new PSSOpenRangeListExpression();
		ranges.addOpenRangeValueExpression(new PSSOpenRangeValueExpression(new Leaf("A", 1, t(4, false), log)));
		ranges.addOpenRangeValueExpression(new PSSOpenRangeValueExpression(new Leaf("B", 2, t(4, false), log),
			new Leaf("C", 7, t(4, false), log)));
		PSSExpression in_ranges = new PSSInExpression(new Leaf("L", 6, t(8, false), log), ranges);
		assertEquals(PSSBoolVal.TRUE, in_ranges.evalAt(null, PSSExprType.BOOL));
		assertEquals(List.of("L", "A", "B", "C"), log);
		log.clear();
		PSSAggregateExpression items = new PSSAggregateExpression();
		items.addExpression(new Leaf("A", 1, t(4, false), log));
		items.addExpression(new Leaf("B", 6, t(4, false), log));
		PSSExpression in_items = new PSSInExpression(new Leaf("L", 6, t(8, false), log), items);
		assertEquals(PSSBoolVal.TRUE, in_items.evalAt(null, PSSExprType.BOOL));
		assertEquals(List.of("L", "A", "B"), log);
		log.clear();
		PSSAggregateExpression other = new PSSAggregateExpression();
		other.addExpression(new Leaf("A", 1, t(4, false), log));
		other.addExpression(new Leaf("N", 6, PSSExprType.NONE, log));
		new PSSInExpression(new Leaf("L", 6, t(8, false), log), other).evalAt(null, PSSExprType.BOOL);
		assertFalse(log.contains("L") || log.contains("A") || log.contains("N"), log.toString());
		assertTrue(log.contains("L.eval"), log.toString());
	}

	/** A logical node evaluates both operands, the left first, when the left does not decide. */
	@Test
	void logicalNodesEvaluateTheLeftOperandFirst() {
		List<String> log = new ArrayList<String>();
		PSSExpression t = new PSSPrimaryExpression(PSSBoolVal.TRUE);
		PSSExpression f = new PSSPrimaryExpression(PSSBoolVal.FALSE);
		PSSExpression and = new PSSLogicalAndExpression(new Recording("L", t, log), new Recording("R", f, log));
		assertEquals(PSSBoolVal.FALSE, and.evalAt(null, PSSExprType.BOOL));
		assertEquals(List.of("L.type", "L", "R.type", "R"), log);
		log.clear();
		PSSExpression or = new PSSLogicalOrExpression(new Recording("L", f, log), new Recording("R", t, log));
		assertEquals(PSSBoolVal.TRUE, or.evalAt(null, PSSExprType.BOOL));
		assertEquals(List.of("L.type", "L", "R.type", "R"), log);
	}

	/** Wraps an expression and records each typing and each evaluation of it. */
	private static final class Recording extends PSSExpression {
		private final String m_name;
		private final PSSExpression m_inner;
		private final List<String> m_log;

		Recording(String name, PSSExpression inner, List<String> log) {
			m_name = name;
			m_inner = inner;
			m_log = log;
		}

		@Override
		public PSSExprType selfType(PSSInst scope) {
			m_log.add(m_name + ".type");
			return m_inner.selfType(scope);
		}

		@Override
		public PSSVal eval(PSSInst var) {
			m_log.add(m_name + ".eval");
			return m_inner.eval(var);
		}

		@Override
		public PSSVal evalAt(PSSInst scope, PSSExprType p) {
			m_log.add(m_name);
			return m_inner.evalAt(scope, p);
		}
	}

	/**
	 * PSS 3.1 Section 8.4.4: a left operand that decides the result ends the evaluation,
	 * and the right operand is neither evaluated nor typed.
	 */
	@Test
	void aDecidingLeftOperandShortCircuits() {
		List<String> log = new ArrayList<String>();
		PSSExpression t = new PSSPrimaryExpression(PSSBoolVal.TRUE);
		PSSExpression f = new PSSPrimaryExpression(PSSBoolVal.FALSE);
		PSSExpression and = new PSSLogicalAndExpression(new Recording("L", f, log), new Recording("R", t, log));
		assertEquals(PSSBoolVal.FALSE, and.evalAt(null, PSSExprType.BOOL));
		assertEquals(List.of("L.type", "L"), log);
		log.clear();
		PSSExpression or = new PSSLogicalOrExpression(new Recording("L", t, log), new Recording("R", f, log));
		assertEquals(PSSBoolVal.TRUE, or.evalAt(null, PSSExprType.BOOL));
		assertEquals(List.of("L.type", "L"), log);
	}

	/** A shift types its amount on its own: the amount is not evaluated at the left type. */
	@Test
	void aShiftAmountIsSelfDetermined() {
		List<String> log = new ArrayList<String>();
		// 1 << 17 at bit[4] is 0; the amount 17 converted to bit[4] would be 1 and give 2
		PSSExpression shl = new PSSLeftShiftExpression(new Leaf("L", 1, t(4, false), log),
			new Leaf("R", 17, t(8, false), log));
		assertEquals(t(4, false), shl.selfType(null));
		assertAt(BigInteger.ZERO, shl.evalAt(null, t(4, false)), t(4, false), "1 << 17");
		// the left operand is at p: 1 << 4 at bit[8] is 16, at bit[4] it is 0
		PSSExpression wide = new PSSLeftShiftExpression(new Leaf("L", 1, t(4, false), log), new Leaf("R", 4, t(3, false), log));
		assertAt(big(16), wide.evalAt(null, t(8, false)), t(8, false), "1 << 4");
		assertAt(BigInteger.ZERO, wide.evalAt(null, t(4, false)), t(4, false), "1 << 4");
	}
}
