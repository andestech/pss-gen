package pssgen.expr;

import static org.junit.jupiter.api.Assertions.*;

import java.math.BigInteger;
import java.nio.file.Path;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import pssgen.inst.PSSInst;
import pssgen.model.PSSIntModel;
import pssgen.value.PSSBoolVal;
import pssgen.value.PSSVal;

/**
 * A negative sized signed number and a cast to a signed integer type as operands of a
 * comparison: where the visitor places their nodes, the value eval of a node gives by the
 * common type of the operands of the comparison (PSS 3.1 Table 22, Section 8.7.1), and that
 * the typed evaluation and the closed tests of an expression take the nodes as the literal
 * and the cast.
 */
class PSSComparisonContextTest {

	@TempDir
	Path tmp;

	private TypedFixture f;

	@BeforeEach
	void build() throws Exception {
		f = new TypedFixture(tmp);
		f.set("x8", 128);
		f.set("s8", -128);
		f.set("iy32", -128);
		f.set("a4", 1);
		f.set("a8", 200);
	}

	/** The operator in e when e is the node of an operator on a placed operand; else e. */
	private static PSSExpression operator(PSSExpression e) {
		return e.getClass() == PSSComparedOperationExpression.class ? ((PSSComparedOperationExpression) e).m_operation : e;
	}

	private static boolean compared(PSSExpression e) {
		return e.getClass() == PSSComparedOperationExpression.class;
	}

	private static PSSExpression left(PSSExpression e) {
		return PSSLiterals.operands(operator(e))[0];
	}

	private static PSSExpression right(PSSExpression e) {
		return PSSLiterals.operands(operator(e))[1];
	}

	private static boolean number(PSSExpression e) {
		return e.getClass() == PSSSignedNumberExpression.class;
	}

	private static boolean literal(PSSExpression e) {
		return e.getClass() == PSSPrimaryExpression.class;
	}

	private static boolean signedCast(PSSExpression e) {
		return e.getClass() == PSSSignedCastExpression.class;
	}

	private long eval(PSSExpression e) {
		return e.eval(f.root).toBigInteger().longValueExact();
	}

	private PSSVal eval(String text) {
		return TypedFixture.expr(text).eval(f.root);
	}

	// --- a sized signed number

	/** Each relational and equality operator places a negative sized signed operand. */
	@Test
	void aComparisonPlacesTheNumberOnEitherSide() {
		for (String op : new String[] { "==", "!=", "<", "<=", ">", ">=" }) {
			assertTrue(number(right(TypedFixture.expr("x8 " + op + " 8'sh80"))), op);
			assertTrue(number(left(TypedFixture.expr("8'sh80 " + op + " x8"))), op);
			assertEquals(PSSComparedPathExpression.class, left(TypedFixture.expr("x8 " + op + " 8'sh80")).getClass(), op);
		}
	}

	/** A number that is not negative, or not signed, or without a size, stays a literal. */
	@Test
	void otherNumbersStayLiterals() {
		assertTrue(literal(right(TypedFixture.expr("x8 == 8'sh7F"))));
		assertTrue(literal(right(TypedFixture.expr("x8 == 8'h80"))));
		assertTrue(literal(right(TypedFixture.expr("x8 == 128"))));
		assertTrue(literal(right(TypedFixture.expr("x8 == 'sh80"))));
	}

	/** Outside a comparison the number is the literal: no operand gives it a context to read. */
	@Test
	void noComparisonNoNode() {
		assertTrue(literal(right(TypedFixture.expr("x8 + 8'sh80"))));
		assertTrue(literal(TypedFixture.expr("8'sh80")));
		assertEquals(PSSCastExpression.class, TypedFixture.expr("(int[8]) 200").getClass());
		assertEquals(PSSCastExpression.class, right(TypedFixture.expr("x8 + (int[8]) 200")).getClass());
	}

	/**
	 * The operators that pass the type of their context to an operand are looked through;
	 * a shift amount, the operand of a cast and the operands of a logical operator have a
	 * context of their own.
	 */
	@Test
	void thePlacementFollowsThePropagationOfTheContext() {
		for (String op : new String[] { "+", "-", "*", "/", "%", "&", "|", "^" }) {
			assertTrue(number(left(right(TypedFixture.expr("x8 == (8'sh80 " + op + " a4)")))), op);
			assertTrue(signedCast(right(right(TypedFixture.expr("x8 == (a4 " + op + " (int[8]) 200)")))), op);
			assertTrue(literal(right(right(TypedFixture.expr("x8 == (a4 " + op + " 3)")))), op);
			assertTrue(compared(right(TypedFixture.expr("x8 == (8'sh80 " + op + " a4)"))), op);
			assertFalse(compared(right(TypedFixture.expr("x8 == (a4 " + op + " 3)"))), op);
		}
		assertTrue(compared(right(TypedFixture.expr("x8 == -8'sh80"))));
		PSSExpression minus = operator(right(TypedFixture.expr("x8 == -8'sh80")));
		assertEquals(PSSUnaryMinusExpression.class, minus.getClass());
		assertTrue(number(((PSSUnaryMinusExpression) minus).m_exp));
		PSSExpression not = operator(right(TypedFixture.expr("x8 == ~8'sh80")));
		assertTrue(number(((PSSBitwiseNotExpression) not).m_exp));
		PSSRightShiftExpression shift = (PSSRightShiftExpression) operator(right(TypedFixture.expr("x8 == (8'sh80 >> 4'sh8)")));
		assertTrue(number(shift.m_left));
		assertTrue(literal(shift.m_right));
		PSSLeftShiftExpression lshift = (PSSLeftShiftExpression) operator(right(TypedFixture.expr("x8 == (8'sh80 << 4'sh8)")));
		assertTrue(number(lshift.m_left));
		assertTrue(literal(lshift.m_right));
		PSSCastExpression cast = (PSSCastExpression) right(TypedFixture.expr("x8 == (bit[8]) 8'sh80"));
		assertEquals(PSSCastExpression.class, cast.getClass(), "a cast to an unsigned type is not placed");
		assertTrue(literal(cast.m_rhs_expression));
		PSSCastExpression inner = (PSSCastExpression) right(TypedFixture.expr("x8 == (int[9]) (int[8]) 200"));
		assertTrue(signedCast(inner));
		assertEquals(PSSCastExpression.class, inner.m_rhs_expression.getClass(), "the operand of a cast is not placed");
		PSSExpression and = right(TypedFixture.expr("b == (x8 == 8'sh80 && b)"));
		assertTrue(number(right(left(and))), "the nested comparison places its own operand");
	}

	/** An expression without an operand of the two kinds is built with the nodes as written. */
	@Test
	void anExpressionWithoutSuchAnOperandIsBuiltAsWritten() {
		PSSExpression e = TypedFixture.expr("x8 == (a4 + 3) * 2");
		assertEquals(PSSEqualExpression.class, e.getClass());
		assertEquals(PSSMulExpression.class, right(e).getClass());
		assertEquals(PSSAddExpression.class, left(right(e)).getClass());
		assertTrue(literal(right(left(right(e)))));
	}

	/**
	 * Next to an unsigned operand the number is its bits, zero-extended; next to signed
	 * operands, or to one of no integer type, it is its value.
	 */
	@Test
	void theNumberFollowsTheCommonTypeOfTheOperands() {
		assertEquals(128, eval(right(TypedFixture.expr("x8 == 8'sh80"))));
		assertEquals(128, eval(right(TypedFixture.expr("xa == 8'sh80"))), "zero-extended to bit[32]");
		assertEquals(-128, eval(right(TypedFixture.expr("s8 == 8'sh80"))));
		assertEquals(-128, eval(right(TypedFixture.expr("iy32 == 8'sh80"))));
		assertEquals(-128, eval(right(TypedFixture.expr("c == 8'sh80"))), "an enum operand: no integer type");
		assertEquals(-128, eval(right(TypedFixture.expr("4'sh8 == 8'sh80"))), "two signed numbers");
		assertEquals(-8, eval(left(TypedFixture.expr("4'sh8 == 8'sh80"))));
		assertEquals(128, eval(left(right(TypedFixture.expr("s8 == (8'sh80 + x8)")))), "x8 makes the context unsigned");
		assertEquals(255, eval(right(TypedFixture.expr("x8 == 8'shF"))), "4.6.1: 8'shF is -1");
	}

	/**
	 * An operator on a placed operand has the bits of an unsigned comparison only, and its
	 * result on unbounded integers under a signed one. x8 is 128, a4 is 1, a8 is 200.
	 */
	@Test
	void anOperatorOnThePlacedOperandHasTheBitsOfTheComparison() {
		assertEquals(127, eval(right(TypedFixture.expr("x8 == (a8 + 8'shB7)"))), "200 + 183 in 8 bits");
		assertEquals(128, eval(right(TypedFixture.expr("x8 == -8'sh80"))));
		assertEquals(126, eval(right(TypedFixture.expr("x8 == ~8'sh81"))));
		assertEquals(56, eval(right(TypedFixture.expr("x8 == -(int[8]) 200"))));
		assertEquals(4294967168L, eval(right(TypedFixture.expr("xa == -8'sh80"))), "128 negated in 32 bits");
		assertEquals(64, eval(right(TypedFixture.expr("x8 == ((a8 + 8'shB8) / 4'd2)"))), "the sum is 128 in 8 bits");
		assertEquals(-129, eval(right(TypedFixture.expr("s8 == (8'sh80 - 4'sd1)"))), "signed: as eval gives it");
		PSSVal v = right(TypedFixture.expr("x8 == (a8 + 8'shB7)")).eval(f.root);
		assertEquals(8, ((PSSIntModel) v.getTypeModel()).getSize());
		assertFalse(((PSSIntModel) v.getTypeModel()).isSigned());
	}

	/**
	 * The linear form of an operator on a placed operand is that of the operator under a
	 * signed comparison; under an unsigned one a constant has its value in the bits of the
	 * comparison, and a form with a variable is none.
	 */
	@Test
	void theLinearFormOfAnOperatorOnThePlacedOperand() {
		PSSLinear c = PSSLinear.of(right(TypedFixture.expr("x8 == (a8 + 8'shB7)")), f.root, i -> false);
		assertTrue(c.terms().isEmpty());
		assertEquals(BigInteger.valueOf(127), c.constant());
		PSSInst a8 = TypedFixture.expr("a8").getInst(f.root);
		assertNull(PSSLinear.of(right(TypedFixture.expr("x8 == (a8 + 8'shB7)")), f.root, i -> i == a8));
		PSSInst s8 = TypedFixture.expr("s8").getInst(f.root);
		PSSLinear s = PSSLinear.of(right(TypedFixture.expr("iy32 == (s8 + 8'shB7)")), f.root, i -> i == s8);
		assertEquals(BigInteger.valueOf(-73), s.constant());
		assertEquals(1, s.terms().size());
	}

	/** The unsigned value has the bit size of the number and an unsigned type. */
	@Test
	void theUnsignedValueHasTheTypeOfTheBits() {
		PSSVal v = right(TypedFixture.expr("x8 == 8'sh80")).eval(f.root);
		PSSIntModel m = (PSSIntModel) v.getTypeModel();
		assertEquals(8, m.getSize());
		assertFalse(m.isSigned());
		PSSVal s = right(TypedFixture.expr("s8 == 8'sh80")).eval(f.root);
		assertTrue(((PSSIntModel) s.getTypeModel()).isSigned());
		PSSVal c = right(TypedFixture.expr("x8 == (int[8]) 200")).eval(f.root);
		assertEquals(8, ((PSSIntModel) c.getTypeModel()).getSize());
		assertFalse(((PSSIntModel) c.getTypeModel()).isSigned());
	}

	/** The comparison over unbounded integers holds where the typed comparison holds. */
	@Test
	void theComparisonHoldsAsTheTypedOneDoes() {
		for (String text : new String[] { "x8 == 8'sh80", "s8 == 8'sh80", "iy32 == 8'sh80", "x8 != 8'shFE",
			"x8 >= 8'sh80", "x8 < 8'shFF", "s8 < 8'shFF", "8'sh80 <= x8", "x8 == (8'sh7F + 1)",
			"x8 in [8'sh80..8'shFF]", "s8 in [8'sh80..8'shFF]", "x8 in [8'sh80]", "x8 in {8'sh80, 3}",
			"a8 == (int[8]) 200", "a8 == (int[8]) a8", "xa != (int[8]) 200", "s8 < (int[8]) 200",
			"iy32 < (int[8]) 200", "a8 in [(int[8]) 200]" }) {
			PSSExpression e = TypedFixture.expr(text);
			assertEquals(PSSBoolVal.TRUE, e.eval(f.root), "eval " + text);
			assertEquals(PSSBoolVal.TRUE, PSSTyped.value(e, f.root), "typed " + text);
		}
		assertEquals(PSSBoolVal.FALSE, eval("x8 == 4'sh8"));
		assertEquals(PSSBoolVal.FALSE, eval("s8 in [8'sh80..8'shFF] && x8 < 8'sh80"));
		assertEquals(PSSBoolVal.FALSE, eval("s8 == (int[8]) a8"));
	}

	/**
	 * 'in': over a range list or a value list every item and bound joins the context; over
	 * a collection its element type does, and only the left side is placed.
	 */
	@Test
	void inPlacesByTheItemsOrTheElementType() {
		PSSInExpression ranges = (PSSInExpression) TypedFixture.expr("s8 in [8'sh80..8'shFF, x8]");
		PSSOpenRangeValueExpression first = ((PSSOpenRangeListExpression) ranges.m_right).getList().get(0);
		assertTrue(number(first.m_begin));
		assertTrue(number(first.m_end));
		assertEquals(128, eval(first.m_begin), "the item x8 makes the context unsigned");
		assertEquals(255, eval(first.m_end));
		PSSInExpression signed = (PSSInExpression) TypedFixture.expr("s8 in [8'sh80..8'shFF]");
		assertEquals(-128, eval(((PSSOpenRangeListExpression) signed.m_right).getList().get(0).m_begin));
		PSSInExpression list = (PSSInExpression) TypedFixture.expr("x8 in {8'sh80, 3}");
		assertEquals(PSSAggregateExpression.class, list.m_right.getClass());
		assertTrue(number(((PSSAggregateExpression) list.m_right).getList().get(0)));
		assertEquals(128, eval(((PSSAggregateExpression) list.m_right).getList().get(0)));
		PSSInExpression unsigned = (PSSInExpression) TypedFixture.expr("8'sh80 in l8");
		assertTrue(number(unsigned.m_left));
		assertEquals(128, eval(unsigned.m_left), "the element type bit[8]");
		PSSInExpression elem = (PSSInExpression) TypedFixture.expr("8'sh80 in li8");
		assertEquals(-128, eval(elem.m_left), "the element type int[8]");
		PSSInExpression cast = (PSSInExpression) TypedFixture.expr("(int[8]) 200 in l8");
		assertTrue(signedCast(cast.m_left));
		assertEquals(200, eval(cast.m_left));
		PSSInExpression plain = (PSSInExpression) TypedFixture.expr("x8 in [1..3]");
		assertEquals(PSSOpenRangeListExpression.class, plain.m_right.getClass());
		assertTrue(literal(((PSSOpenRangeListExpression) plain.m_right).getList().get(0).m_begin));
	}

	/** The typed evaluation of the number node is that of the literal: int[8], -128. */
	@Test
	void theTypedEvaluationIsThatOfTheLiteral() {
		PSSExpression n = right(TypedFixture.expr("x8 == 8'sh80"));
		assertEquals(PSSExprType.of(8, true), n.selfType(f.root));
		assertEquals(BigInteger.valueOf(-128), PSSTyped.value(n, f.root).toBigInteger());
		assertEquals(TypedFixture.expr("8'sh80").getText(), n.getText());
	}

	// --- a cast to a signed integer type

	/** A comparison places a cast to a signed integer type, whatever its operand. */
	@Test
	void aComparisonPlacesACastToASignedType() {
		assertTrue(signedCast(right(TypedFixture.expr("x8 == (int[8]) 200"))));
		assertTrue(signedCast(left(TypedFixture.expr("(int) a8 < x8"))));
		assertTrue(signedCast(right(TypedFixture.expr("x8 == (int[8]) a8"))));
		assertEquals(PSSCastExpression.class, right(TypedFixture.expr("x8 == (bit[8]) a8")).getClass());
	}

	/**
	 * Next to an unsigned operand a negative result of the cast is its bits at the casting
	 * type, zero-extended; next to signed operands it is the value of the cast. A result
	 * that is not negative is the same number in both.
	 */
	@Test
	void theCastFollowsTheCommonTypeOfTheOperands() {
		assertEquals(200, eval(right(TypedFixture.expr("x8 == (int[8]) 200"))));
		assertEquals(200, eval(right(TypedFixture.expr("xa == (int[8]) 200"))), "zero-extended to bit[32]");
		assertEquals(200, eval(right(TypedFixture.expr("x8 == (int[8]) a8"))));
		assertEquals(-56, eval(right(TypedFixture.expr("s8 == (int[8]) 200"))));
		assertEquals(-56, eval(right(TypedFixture.expr("iy32 == (int[8]) a8"))));
		assertEquals(-56, eval(right(TypedFixture.expr("c == (int[8]) 200"))), "an enum operand: no integer type");
		assertEquals(100, eval(right(TypedFixture.expr("x8 == (int[8]) 100"))));
		assertEquals(100, eval(right(TypedFixture.expr("s8 == (int[8]) 100"))));
		assertEquals(201, eval(right(TypedFixture.expr("x8 == (int[8]) 200 + 1"))), "the cast under '+'");
	}

	/** The typed evaluation of the cast node is that of the cast: int[8], -56. */
	@Test
	void theTypedEvaluationIsThatOfTheCast() {
		PSSExpression n = right(TypedFixture.expr("x8 == (int[8]) a8"));
		assertEquals(PSSExprType.of(8, true), n.selfType(f.root));
		assertEquals(BigInteger.valueOf(-56), PSSTyped.value(n, f.root).toBigInteger());
		assertEquals(TypedFixture.expr("(int[8]) a8").getText(), n.getText());
		assertEquals(1, n.getInsts(f.root).size());
		assertEquals(BigInteger.ONE,
			PSSTyped.value(TypedFixture.expr("(int) (a8 == (int[8]) a8)"), f.root).toBigInteger(),
			"a placed cast in the operand of a cast");
	}

	// --- a path of a signed type

	/**
	 * A path that is itself an operand of a comparison is placed; a path inside an operator
	 * and a part-select are not.
	 */
	@Test
	void aComparisonPlacesItsPathOperands() {
		assertEquals(PSSComparedPathExpression.class, left(TypedFixture.expr("s8 == 8'h80")).getClass());
		assertEquals(PSSComparedPathExpression.class, right(TypedFixture.expr("x8 == s8")).getClass());
		PSSInExpression in = (PSSInExpression) TypedFixture.expr("s8 in [8'h80..8'hFF, x8]");
		assertEquals(PSSComparedPathExpression.class, in.m_left.getClass());
		assertEquals(PSSRefPathExpression.class, left(right(TypedFixture.expr("x8 == (s8 + a4)"))).getClass());
		assertEquals(PSSRefPathExpression.class, left(TypedFixture.expr("s8[7:0] == 8'h80")).getClass());
	}

	/**
	 * A signed path under an unsigned comparison gives the bits of its value (PSS 3.1
	 * Section 8.7.1); under a signed comparison, and outside one, its value.
	 */
	@Test
	void aSignedPathIsReadByTheTypeOfTheComparison() {
		assertEquals(128, eval(left(TypedFixture.expr("s8 == 8'h80"))));
		assertEquals(-128, eval(left(TypedFixture.expr("s8 == 8'sh80"))));
		assertEquals(-128, eval(left(TypedFixture.expr("s8 < 0"))));
		assertEquals(128, eval(right(TypedFixture.expr("x8 == s8"))));
		assertEquals(PSSBoolVal.TRUE, eval("s8 == 8'h80"));
		assertEquals(PSSBoolVal.TRUE, eval("s8 > 8'h01"));
		assertEquals(PSSBoolVal.TRUE, eval("x8 == s8"));
		assertEquals(PSSBoolVal.TRUE, eval("s8 in [8'h80..8'hFF]"));
		assertEquals(PSSBoolVal.TRUE, eval("s8 < 0"));
		assertEquals(PSSBoolVal.FALSE, eval("s8 == 8'sh7F"));
		PSSExpression s = left(TypedFixture.expr("s8 == 8'h80"));
		assertEquals(PSSExprType.of(8, true), s.selfType(f.root));
		assertEquals(BigInteger.valueOf(-128), PSSTyped.value(s, f.root).toBigInteger());
	}

	/**
	 * The linear form of a signed path read by its bits: the value eval gives when the
	 * field is not drawn, none when it is; byBits gives the two forms of a drawn field.
	 */
	@Test
	void theLinearFormOfASignedPathReadByItsBits() {
		PSSInst s8 = TypedFixture.expr("s8").getInst(f.root);
		PSSExpression s = left(TypedFixture.expr("s8 == 8'h80"));
		assertEquals(BigInteger.valueOf(128), PSSLinear.of(s, f.root, i -> false).constant());
		assertNull(PSSLinear.of(s, f.root, i -> i == s8));
		assertNull(PSSLinear.byBits(s, f.root, i -> false));
		PSSLinear[] forms = PSSLinear.byBits(s, f.root, i -> i == s8);
		assertEquals(2, forms.length);
		assertEquals(BigInteger.ZERO, forms[0].constant());
		assertEquals(BigInteger.valueOf(256), forms[1].constant());
		assertNull(PSSLinear.byBits(left(TypedFixture.expr("s8 == 8'sh80")), f.root, i -> i == s8));
	}

	// --- the closed tests

	/** The closed tests of an expression and the linear form take the nodes as a literal and a cast. */
	@Test
	void theClosedTestsTakeTheNodesAsALiteralAndACast() {
		assertTrue(PSSLiterals.only(TypedFixture.expr("4'h8 == 4'sh8")));
		assertTrue(PSSLiterals.only(TypedFixture.expr("4'h8 == (int[4]) 8")));
		assertFalse(PSSLiterals.only(TypedFixture.expr("4'h8 == (int[4]) (4 + 4)")), "as a cast of another operand");
		assertTrue(PSSPathReads.closed(TypedFixture.expr("x8 == 8'sh80")));
		assertEquals(1, PSSPathReads.paths(TypedFixture.expr("x8 == 8'sh80")).size());
		assertTrue(PSSPathReads.closed(TypedFixture.expr("x8 == (int[8]) a8")));
		assertEquals(2, PSSPathReads.paths(TypedFixture.expr("x8 == (int[8]) a8")).size());
		PSSExpression n = right(TypedFixture.expr("x8 == 8'sh80"));
		assertTrue(n.getInsts(f.root).isEmpty());
		assertEquals(BigInteger.valueOf(128), PSSLinear.of(n, f.root, i -> false).constant());
		PSSExpression s = right(TypedFixture.expr("s8 == 8'sh80"));
		assertEquals(BigInteger.valueOf(-128), PSSLinear.of(s, f.root, i -> false).constant());
		assertNull(PSSLinear.of(right(TypedFixture.expr("x8 == (int[8]) a8")), f.root, i -> false));
	}
}
