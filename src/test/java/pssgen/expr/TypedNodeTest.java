package pssgen.expr;

import static org.junit.jupiter.api.Assertions.*;

import java.math.BigInteger;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import pssgen.inst.PSSArrayInst;
import pssgen.inst.PSSEnumInst;
import pssgen.inst.PSSInst;
import pssgen.inst.PSSListInst;
import pssgen.inst.PSSScope;
import pssgen.inst.PSSSetInst;
import pssgen.model.PSSBoolModel;
import pssgen.model.PSSIntModel;
import pssgen.model.PSSListModel;
import pssgen.model.PSSMapModel;
import pssgen.model.PSSModel;
import pssgen.util.PSSException;
import pssgen.value.PSSBoolVal;
import pssgen.value.PSSIntVal;
import pssgen.value.PSSMapVal;
import pssgen.value.PSSVal;

/**
 * The evaluation of each node at the types of PSS 3.1 Section 8.7: as a self-determined
 * expression (PSSTyped.value) and as the source of an assignment-like context
 * (PSSTyped.assign). Where the typed value differs from eval, the eval value is checked
 * too, so that each case shows the typed rule; a comparison that converts a signed path
 * operand (PSSComparedPathExpression) has the typed value under eval as well.
 */
class TypedNodeTest {

	@TempDir
	Path tmp;

	private TypedFixture f;

	@BeforeEach
	void build() throws Exception {
		f = new TypedFixture(tmp);
		f.set("n4", 15);
		f.set("a4", 12);
		f.set("b4", 10);
		f.set("x8", 0xf0);
		f.set("y12", 0xff0);
		f.set("a8", 200);
		f.set("b8", 100);
		f.set("a5", 5);
		f.set("b10", 10);
		f.set("xa", 0xFFFFFFFFL);
		f.set("p1", 1);
		f.set("p3", 3);
		f.set("m4", -4);
		f.set("p2", 2);
		f.set("i3", -1);
		f.set("b", PSSBoolVal.TRUE);
	}

	private static BigInteger pow2(int n) {
		return BigInteger.ONE.shiftLeft(n);
	}

	private PSSVal value(String text) {
		return PSSTyped.value(TypedFixture.expr(text), f.root);
	}

	private PSSVal eval(String text) {
		return TypedFixture.expr(text).eval(f.root);
	}

	private PSSVal assign(String text, PSSModel target) {
		return PSSTyped.assign(TypedFixture.expr(text), f.root, target);
	}

	private static PSSModel bit(int w) {
		return new PSSIntModel(w, false);
	}

	private static final PSSModel INT = new PSSIntModel(PSSIntModel.INT_SIZE, true);

	private static void assertInt(long expected, PSSVal v, String what) {
		assertInt(BigInteger.valueOf(expected), v, what);
	}

	private static void assertInt(BigInteger expected, PSSVal v, String what) {
		assertTrue(v instanceof PSSIntVal, what + ": " + v);
		assertEquals(expected, v.toBigInteger(), what);
	}

	private PSSExprType type(String text) {
		return TypedFixture.expr(text).selfType(f.root);
	}

	/** The enum field c set to an item of color_e. */
	private void color(String item) {
		f.set("c", ((PSSEnumInst) f.field("c")).itemValue(item, null));
	}

	/** The typed value of text is the value eval gives, or the error eval raises. */
	private void assertAsEval(String text) {
		PSSVal e;
		try {
			e = eval(text);
		} catch (PSSException x) {
			PSSException t = assertThrows(PSSException.class, () -> value(text), text);
			assertEquals(x.getMessage(), t.getMessage(), text);
			return;
		}
		PSSVal v = value(text);
		assertEquals(e.getClass(), v.getClass(), text);
		assertEquals(e.getText(), v.getText(), text);
	}

	// --- arithmetic and bitwise operators

	/** Example 42: x8 + y12 is 12 bits; in a 16-bit context it is 16 bits. */
	@Test
	void aSumIsAtTheLargerTypeOrTheWiderTarget() {
		assertEquals(PSSBoolVal.TRUE, value("(x8 + y12) == 12'he0"));
		assertEquals(PSSBoolVal.FALSE, eval("(x8 + y12) == 12'he0"));
		assertInt(4320, assign("x8 + y12", bit(16)), "z16");
		assertInt(0xe0, value("x8 + y12"), "x8 + y12");
	}

	@Test
	void sizedOperandsWrapAtTheirSize() {
		assertEquals(PSSBoolVal.TRUE, value("(n4 + 4'h1) == 4'h0"));
		assertEquals(PSSBoolVal.TRUE, value("(n4 << 1) == 4'he"));
		assertInt(3, value("(a4 + b4) / 4'h2"), "(12 + 10) at bit[4] is 6");
		assertInt(0, value("(a4 + b4) % 4'h2"), "6 % 2");
		assertInt(11, value("(a4 + b4) / 2"), "2 is an unsized number: the sum is at bit[65]");
		assertInt(8, value("a4 & 4'hA"), "1100 & 1010");
		assertInt(14, value("a4 | 4'hA"), "1100 | 1010");
		assertInt(6, value("a4 ^ 4'hA"), "1100 ^ 1010");
		assertInt(7, value("(a4 * 4'h2) - 4'h1"), "24 at bit[4] is 8");
	}

	/** Table 22: bit[32] - bit[32] is unsigned, never below 0. */
	@Test
	void anUnsignedDifferenceIsNotNegative() {
		assertEquals(PSSBoolVal.FALSE, value("a5 - b10 < 0"));
		assertEquals(PSSBoolVal.TRUE, eval("a5 - b10 < 0"));
		assertInt(pow2(32).subtract(BigInteger.valueOf(5)), value("a5 - b10"), "a5 - b10");
	}

	/** PSS 3.1 Section 8.7.1: int[3] -1 under bit[8] is zero-extended from its 3 bits. */
	@Test
	void aSignedOperandUnderAnUnsignedTypeIsZeroExtended() {
		assertInt(7, value("i3 + x8 - x8"), "i3 at bit[8]");
		assertInt(-1, eval("i3 + x8 - x8"), "eval");
	}

	@Test
	void unaryOperatorsAreAtTheOperandType() {
		f.set("n4", 1);
		assertInt(15, value("-n4"), "-1 at bit[4]");
		f.set("n4", 0);
		assertInt(15, value("~n4"), "~0 at bit[4]");
	}

	/**
	 * The operand of a unary operator is at the type of its context: a4 + b4 is 22 at
	 * bit[8] and 6 at bit[4].
	 */
	@Test
	void aUnaryOperandIsAtTheContextType() {
		assertInt(234, assign("-(a4 + b4)", bit(8)), "-22 at bit[8]; -6 at bit[4] would be 10");
		assertInt(233, assign("~(a4 + b4)", bit(8)), "~22 at bit[8]; ~6 at bit[4] would be 9");
		assertInt(218, value("-(a4 + b4) + x8"), "(234 + 240) at bit[8]");
		assertInt(10, value("-(a4 + b4)"), "-6 at bit[4]");
	}

	/**
	 * The arithmetic and bitwise binary nodes (add, subtract, multiply, divide, modulus,
	 * and, or, xor) at the larger type of mixed operands. An int[3] and a wider bit
	 * operand give the type of the bit operand: i3 = -1 is 7 there, and b8 = 100
	 * (0110_0100); at the type of the left operand, int[3], b8 would be -4 and x8 0. A
	 * wider int[8] and a bit[4] give bit[8], which is the type of neither: s8 = -30 is 226
	 * (1110_0010) there, 2 at bit[4] and -30 at int[8]; n4 = 3. The bitwise and keeps only
	 * the low bits of n4, the same at all three types, so it is read through '~', which
	 * has the type of its operand.
	 */
	@Test
	void eachArithmeticAndBitwiseNodeIsAtTheLargerTypeOfMixedOperands() {
		assertInt(23, value("i3 - x8"), "(7 - 240) at bit[8]");
		assertInt(144, value("i3 * x8"), "1680 at bit[8]");
		assertInt(7, value("i3 % b4"), "7 % 10 at bit[4]; -1 % 2 at int[3] would be -1");
		assertInt(4, value("i3 & b8"), "0000_0111 & 0110_0100");
		assertInt(103, value("i3 | b8"), "0000_0111 | 0110_0100");
		assertInt(99, value("i3 ^ b8"), "0000_0111 ^ 0110_0100");
		assertInt(-1, eval("i3 % b4"), "eval");
		assertInt(100, eval("i3 & b8"), "eval");
		f.set("s8", -30);
		f.set("n4", 3);
		assertInt(229, value("s8 + n4"), "226 + 3; bit[4] 5, int[8] -27");
		assertInt(223, value("s8 - n4"), "226 - 3; bit[4] 15, int[8] -33");
		assertInt(166, value("s8 * n4"), "678 at bit[8]; bit[4] 6, int[8] -90");
		assertInt(75, value("s8 / n4"), "226 / 3; bit[4] 0, int[8] -10");
		assertInt(1, value("s8 % n4"), "226 % 3; bit[4] 2, int[8] 0");
		assertInt(253, value("~(s8 & n4)"), "~0000_0010; bit[4] 13, int[8] -3");
		assertInt(227, value("s8 | n4"), "1110_0011; bit[4] 3, int[8] -29");
		assertInt(225, value("s8 ^ n4"), "1110_0001; bit[4] 1, int[8] -31");
		PSSExprType bit8 = PSSExprType.of(8, false);
		for (String op : List.of("+", "-", "*", "/", "%", "&", "|", "^"))
			assertEquals(bit8, type("s8 " + op + " n4"), op);
	}

	/**
	 * PSS 3.1 Table 22: a shift has the type of its left operand whatever the type of the
	 * amount, which only needs a value: an enum amount is its item value. A Boolean
	 * amount is no integer value; it fails as eval fails.
	 */
	@Test
	void aShiftHasTheLeftTypeWhateverTheAmount() {
		f.set("n4", 1);
		color("GREEN");
		assertEquals(PSSExprType.of(4, false), type("n4 << c"));
		assertEquals(PSSExprType.of(8, false), type("x8 >> b"));
		assertInt(0, value("n4 << c"), "1 << 4 at bit[4]");
		assertInt(16, eval("n4 << c"), "eval");
		assertInt(16, assign("n4 << c", bit(8)), "1 << 4 at bit[8]");
		assertThrows(PSSException.class, () -> eval("x8 << b"));
		assertAsEval("x8 << b");
	}

	/**
	 * PSS 3.1 Section 4.6.1, Table 21: an unsized octal number is int[65], an unsized binary
	 * number and an unsized based number are bit[65]; a sized signed number is int of its
	 * size, two's complement.
	 */
	@Test
	void eachLiteralHasItsType() {
		assertEquals(PSSExprType.INT65, type("017"));
		assertEquals(PSSExprType.BIT65, type("0b101"));
		assertEquals(PSSExprType.BIT65, type("'o17"));
		assertEquals(PSSExprType.BIT65, type("'b101"));
		assertEquals(PSSExprType.of(4, true), type("4'sd12"));
		assertInt(15, value("017"), "017");
		assertInt(5, value("0b101"), "0b101");
		assertInt(-4, value("4'sd12"), "4'sd12");
		assertEquals(PSSBoolVal.TRUE, value("(017 - 020) < 0"));
		assertEquals(PSSBoolVal.FALSE, value("(0b1 - 0b10) < 0"));
		assertEquals(PSSBoolVal.FALSE, value("('o1 - 'o2) < 0"));
		assertEquals(PSSBoolVal.TRUE, value("(4'sd12 + 4'sd0) < 4'sd0"));
		assertEquals(PSSBoolVal.FALSE, value("(4'd12 + 4'd0) < 4'd0"));
	}

	/**
	 * An unsized number is 65 bits, so an operator on unsized numbers is at 65 bits; the
	 * typed source of a store into int is not narrowed by assign.
	 */
	@Test
	void wideShiftsAndProductsWrapAtTheUnsizedNumberWidth() {
		assertInt(0, assign("1 << (0xFFFFFFFF + 1)", bit(64)), "1 << 2^32");
		// eval shifts on integers of unlimited size, which do not hold a result of 2^32 bits
		assertThrows(PSSException.class, () -> eval("1 << (0xFFFFFFFF + 1)"));
		assertInt(0, eval("0 << (0xFFFFFFFF + 1)"), "eval, 0 << 2^32");
		assertInt(0, eval("200 >> (0xFFFFFFFF + 1)"), "eval, 200 >> 2^32");
		assertInt(-1, eval("(0 - 8) >> (0xFFFFFFFF + 1)"), "eval, -8 >> 2^32");
		assertInt(pow2(64).negate(), assign("1 << 64", INT), "1 << 64");
		assertEquals(PSSBoolVal.FALSE, value("(1 << 64) > 0"));
		assertInt(pow2(64).subtract(BigInteger.ONE), assign("(1 << 64) - 1", INT), "(1 << 64) - 1");
		// bit[65] keeps 2^64
		assertInt(pow2(64), assign("0x1_0000_0000 * 0x1_0000_0000", INT), "2^32 * 2^32");
	}

	/** Operators on literals need no scope. */
	@Test
	void literalOperatorsNeedNoScope() {
		assertInt(0, PSSTyped.value(TypedFixture.expr("4'hF + 4'h1"), null), "4'hF + 4'h1");
		assertEquals(PSSBoolVal.TRUE, PSSTyped.value(TypedFixture.expr("(4'hF + 4'h1) == 4'h0"), null));
		assertEquals(PSSBoolVal.FALSE, PSSTyped.value(TypedFixture.expr("(4'hF + 4'h1) == 0"), null));
		assertEquals(PSSExprType.of(4, false), TypedFixture.expr("4'hF + 4'h1").selfType(null));
	}

	// --- casts

	/**
	 * PSS 3.1 Section 7.12.1 d): the operand in the context of the casting type, then
	 * truncated.
	 */
	@Test
	void aCastTruncatesToTheCastingType() {
		assertInt(-56, value("(int[8]) 200"), "(int[8]) 200");
		assertInt(-4, value("(int[4]) 12"), "(int[4]) 12");
		assertInt(-1, value("(int[16]) 0xFFFF"), "(int[16]) 0xFFFF");
		assertInt(480, value("(bit[16]) (x8 + x8)"), "(bit[16]) (x8 + x8)");
		assertInt(224, value("(bit[8]) (x8 + x8)"), "(bit[8]) (x8 + x8)");
		assertInt(-1, value("(int[128]) i3"), "(int[128]) i3");
		assertInt(-1, eval("(int[128]) i3"), "eval");
		assertInt(-56, eval("(int[8]) 200"), "eval");
		assertInt(224, eval("(bit[8]) (x8 + x8)"), "eval");
	}

	/**
	 * The operand of a cast is at its own type widened to the casting type, not at the
	 * type of the context: (a4 + b4) >> 1 is 3 at bit[4] and 11 at bit[8].
	 */
	@Test
	void aCastOperandIsNotAtTheContextType() {
		assertInt(3, assign("(bit[4]) ((a4 + b4) >> 4'h1)", bit(8)), "6 >> 1");
		assertInt(243, value("((bit[4]) ((a4 + b4) >> 4'h1)) + x8"), "3 + 240 at bit[8]");
		assertInt(11, eval("(bit[4]) ((a4 + b4) >> 4'h1)"), "eval");
		assertInt(22, value("(bit[8]) (a4 + b4)"), "the operand at bit[8]");
	}

	/** A cast to bool of the operand text, which the visitor does not build. */
	private static PSSCastExpression toBool(String text) {
		return new PSSCastExpression(PSSBoolModel.getInstance(), TypedFixture.expr(text), "", "");
	}

	/** PSS 3.1 Table 21: a cast has the casting type, whatever its operand. */
	@Test
	void aCastHasTheCastingTypeWhateverTheOperand() {
		assertEquals(PSSExprType.of(4, false), type("(bit[4]) c"));
		assertEquals(PSSExprType.of(3, true), type("(int[3]) c"));
		assertEquals(PSSExprType.INT32, type("(int) b"));
		assertEquals(PSSExprType.of(4, false), type("(bit[4]) str"));
		// the visitor rejects a cast to bool; the node has the type all the same
		assertEquals(PSSExprType.BOOL, toBool("b8").selfType(f.root));
		assertEquals(PSSExprType.BOOL, toBool("b").selfType(f.root));
		PSSModel color_e = f.model.findObject("color_e");
		assertNotNull(color_e);
		assertEquals(PSSExprType.NONE, new PSSCastExpression(color_e, TypedFixture.expr("4"), "", "").selfType(f.root));
	}

	/**
	 * PSS 3.1 Section 7.12.1 a), b), d): an operand that is not of an integer type has the
	 * value eval of the cast gives, taken at the casting type, wrapped to it. eval gives
	 * the low bits of an item value read at the casting type: (int[3]) GREEN, the bits
	 * 100, is -4. A Boolean value, a literal or a bool field, is 0 for false and 1 for
	 * true; b holds true. A string operand and a cast to bool of an integer fail in eval:
	 * the typed evaluation fails as eval fails.
	 */
	@Test
	void aCastOfAnEnumOrBoolIsTheValueOfEvalAtTheCastingType() {
		color("BLUE");
		assertInt(2, value("(bit[4]) c + (bit[4]) c"), "(9 + 9) at bit[4]");
		assertEquals(PSSExprType.of(4, false), type("(bit[4]) c + (bit[4]) c"));
		assertInt(18, eval("(bit[4]) c + (bit[4]) c"), "eval");
		color("GREEN");
		assertInt(-4, value("(int[3]) c"), "4 at int[3]");
		assertInt(-4, eval("(int[3]) c"), "eval");
		assertInt(0, value("(bit[2]) c"), "the low 2 bits of 4");
		assertInt(0, eval("(bit[2]) c"), "eval");
		assertInt(2, value("(int) true + 1"), "true is 1");
		assertInt(1, value("(int[2]) true + (int[2]) false"), "1 + 0 at int[2]");
		assertEquals(PSSExprType.INT65, type("(int) b + 1"));
		assertInt(2, value("(int) b + 1"), "true is 1");
		assertInt(2, eval("(int) b + 1"), "eval");
		assertAsEval("(int) b + 1");
		assertAsEval("(int) b");
		assertAsEval("(bit[4]) str");
		PSSExpression cast = toBool("b8");
		PSSException e = assertThrows(PSSException.class, () -> cast.eval(f.root));
		PSSException t = assertThrows(PSSException.class, () -> PSSTyped.value(cast, f.root));
		assertEquals(e.getMessage(), t.getMessage());
	}

	// --- operands of kinds that are not integer types

	/** An enum or bool operand: the node evaluates by eval. */
	@Test
	void aNodeWithAnEnumOrBoolOperandIsEval() {
		color("GREEN");
		assertEquals(PSSExprType.NONE, TypedFixture.expr("c + 1").selfType(f.root));
		assertInt(5, value("c + 1"), "GREEN + 1");
		assertEquals(PSSExprType.NONE, TypedFixture.expr("b + 1").selfType(f.root));
		assertInt(2, value("b + 1"), "true + 1");
	}

	/**
	 * '**', which PSSGen rejects: Table 22 gives it the type of the left operand
	 * (PSSExprType.power), but its node does not override selfType, so its selfType is
	 * NONE, and its evalAt is its eval, which fails as eval fails.
	 */
	@Test
	void powerHasNoTypeAndEvaluatesAsEval() {
		PSSExpression pow = new PSSBinaryExpression(new PSSPrimaryExpression(new PSSIntVal(2)), "**",
			new PSSPrimaryExpression(new PSSIntVal(3)));
		assertEquals(PSSExprType.NONE, pow.selfType(f.root));
		PSSException e = assertThrows(PSSException.class, () -> pow.eval(f.root));
		PSSException t = assertThrows(PSSException.class, () -> PSSTyped.value(pow, f.root));
		assertEquals(e.getMessage(), t.getMessage());
	}

	// --- comparisons and logical operators

	/** Two bool operands compare as bools. */
	@Test
	void anEqualityOfTwoBoolsComparesTheBools() {
		assertEquals(PSSBoolVal.FALSE, value("(a8 < b8) == (b8 < a8)"));
		assertEquals(PSSBoolVal.TRUE, value("(a8 < b8) != (b8 < a8)"));
		assertEquals(PSSBoolVal.TRUE, value("b == true"));
	}

	/**
	 * A relation is at the larger type of its operands, not at the type of either one.
	 * n4 + 4'h1 under bit[65] (the larger of bit[4] and the unsized number) is 16; at bit[4]
	 * it would be 0.
	 */
	@Test
	void aRelationIsAtTheLargerType() {
		assertEquals(PSSBoolVal.FALSE, value("(n4 + 4'h1) < 5"));
		assertEquals(PSSBoolVal.TRUE, value("(n4 + 4'h1) < 17"));
	}

	/**
	 * Example 43: bit[32] x = 1, int y = -10; x < y holds, as y is converted to the
	 * unsigned bit[32].
	 */
	@Test
	void example43() {
		f.set("x32", 1);
		f.set("iy32", -10);
		assertEquals(PSSBoolVal.TRUE, value("x32 < iy32"));
		assertEquals(PSSBoolVal.TRUE, eval("x32 < iy32"));
	}

	/**
	 * Each relational and equality node at the wrapped type bit[4]: n4 + 4'h1 is 0 there,
	 * and n4 + 4'h3 is 2 (18 to eval), compared with 4'h5 (below), 4'h1 (above) and 4'h2
	 * (equal), which gives each node its own pattern of three results.
	 */
	@Test
	void eachRelationalNodeComparesAtTheType() {
		List<String> ops = List.of("<", "<=", ">", ">=", "==", "!=");
		List<String> patterns = List.of("TFF", "TFT", "FTF", "FTT", "FFT", "TTF");
		List<String> rights = List.of("4'h5", "4'h1", "4'h2");
		for (int i = 0; i < ops.size(); i++) {
			for (int j = 0; j < rights.size(); j++) {
				String text = "(n4 + 4'h3) " + ops.get(i) + " " + rights.get(j);
				PSSBoolVal want = patterns.get(i).charAt(j) == 'T' ? PSSBoolVal.TRUE : PSSBoolVal.FALSE;
				assertEquals(want, value(text), text);
			}
		}
		assertEquals(PSSBoolVal.FALSE, eval("(n4 + 4'h3) < 4'h5"));
		assertEquals(PSSBoolVal.FALSE, eval("(n4 + 4'h3) == 4'h2"));
		assertEquals(PSSBoolVal.TRUE, value("(n4 + 4'h1) <= 4'h0"), "<= (< gives false)");
		assertEquals(PSSBoolVal.TRUE, value("4'h0 >= (n4 + 4'h1)"), ">= (> gives false)");
		assertEquals(PSSBoolVal.FALSE, value("(n4 + 4'h1) > 4'h0"), "> (>= gives true)");
		assertEquals(PSSBoolVal.FALSE, value("(n4 + 4'h1) < 4'h0"), "< (<= gives true)");
		assertEquals(PSSBoolVal.FALSE, value("(n4 + 4'h1) != 4'h0"), "!= (== gives true)");
		assertEquals(PSSBoolVal.TRUE, value("(n4 + 4'h1) != 4'h1"), "!=");
		assertEquals(PSSBoolVal.FALSE, eval("(n4 + 4'h1) <= 4'h0"));
		assertEquals(PSSBoolVal.TRUE, eval("(n4 + 4'h1) != 4'h0"));
	}

	@Test
	void logicalOperatorsAreSelfDetermined() {
		assertEquals(PSSBoolVal.FALSE, value("!b"));
		assertEquals(PSSBoolVal.TRUE, value("b && ((n4 + 4'h1) == 4'h0)"));
		assertEquals(PSSBoolVal.FALSE, value("b && ((n4 + 4'h1) == 0)"));
		assertEquals(PSSBoolVal.TRUE, value("!b || (a5 - b10 > 0)"));
		assertEquals(PSSBoolVal.FALSE, value("!b && (a5 - b10 > 0)"));
	}

	// --- in

	/**
	 * The left side and the bounds at their common type. All are int[3] in the first
	 * cell: p1 + p3 is -4 there, in [-4..2].
	 */
	@Test
	void inOverARangeUsesTheCommonType() {
		assertEquals(PSSBoolVal.TRUE, value("(p1 + p3) in [m4..p2]"));
		assertEquals(PSSBoolVal.FALSE, eval("(p1 + p3) in [m4..p2]"));
		assertEquals(PSSBoolVal.TRUE, value("(x8 + y12) in [12'he0]"));
		assertEquals(PSSBoolVal.FALSE, eval("(x8 + y12) in [12'he0]"));
		assertEquals(PSSBoolVal.FALSE, value("(xa + 1) in [0]"));
		assertEquals(PSSBoolVal.TRUE, value("(xa + 1) in [0x1_0000_0000]"));
		assertEquals(PSSBoolVal.TRUE, value("(n4 + 4'h1) in [4'h0, 4'h3..4'h5]"));
		assertEquals(PSSBoolVal.FALSE, value("(n4 + 4'h1) in [0, 3..5]"));
	}

	/**
	 * The left side counts in the common type: n4 + x8 is bit[8], 255, which is not 15;
	 * at bit[4], the type of the item, it would be. A signed bound under an unsigned
	 * left side: m4 = -4 is 4 at bit[4], so [m4..p2] is [4..2] and holds no value, while
	 * at int[3] it would hold n4 = 1.
	 */
	@Test
	void inOverARangeCountsTheLeftSide() {
		assertEquals(PSSBoolVal.FALSE, value("(n4 + x8) in [4'hF]"));
		f.set("n4", 1);
		assertEquals(PSSBoolVal.FALSE, value("n4 in [m4..p2]"));
		assertEquals(PSSBoolVal.FALSE, eval("n4 in [m4..p2]"));
		assertEquals(PSSBoolVal.TRUE, value("n4 in [4'h0..p2]"));
	}

	/**
	 * Example 45: bit[2] x = 3, y = 2; list<int> my_list = {4, 5, 6}; int[3] a = 1,
	 * b = 3, c = -4, d = 2. (x + y) in my_list holds, x + y being 5 at the larger type of
	 * bit[2] and the element type; (x + y) in [a+b..c+d] holds, all three sums being at
	 * bit[3]: 5 in [4..6]. The second result is the same at int[3] (-3 in [-4..-2]);
	 * inOverARangeCountsTheLeftSide separates the unsigned common type from a signed one.
	 */
	@Test
	void example45() {
		f.set("x2", 3);
		f.set("y2", 2);
		PSSListInst my_list = (PSSListInst) f.field("my_list");
		for (int v : new int[] { 4, 5, 6 })
			my_list.pushBack(new PSSIntVal(v));
		f.set("a3", 1);
		f.set("b3", 3);
		f.set("c3", -4);
		f.set("d3", 2);
		assertEquals(PSSBoolVal.TRUE, value("(x2 + y2) in my_list"));
		assertEquals(PSSBoolVal.TRUE, value("(x2 + y2) in [a3+b3..c3+d3]"));
		assertEquals(PSSBoolVal.FALSE, eval("(x2 + y2) in [a3+b3..c3+d3]"));
		PSSExprType bit3 = PSSExprType.of(3, false);
		assertInt(5, TypedFixture.expr("x2 + y2").evalAt(f.root, bit3), "x + y");
		assertInt(4, TypedFixture.expr("a3 + b3").evalAt(f.root, bit3), "a + b");
		assertInt(6, TypedFixture.expr("c3 + d3").evalAt(f.root, bit3), "c + d");
	}

	/**
	 * PSS 3.1 Table 22, Section 4.8.2: over a value list literal, the left side and every
	 * item at their common type.
	 */
	@Test
	void inOverAValueListUsesTheCommonType() {
		f.set("x2", 3);
		f.set("y2", 2);
		f.set("z2", 1);
		assertEquals(PSSBoolVal.TRUE, value("(x2 + y2) in {z2}"), "5 at bit[2] is 1");
		assertEquals(PSSBoolVal.FALSE, eval("(x2 + y2) in {z2}"));
		// bit[4] with int[3] items: m4 = -4 is 4, p2 = 2
		f.set("n4", 4);
		assertEquals(PSSBoolVal.TRUE, value("n4 in {m4, p2}"));
		assertEquals(PSSBoolVal.TRUE, eval("n4 in {m4, p2}"));
		// at int[3], the type of the items, 12 would be -4
		f.set("n4", 12);
		assertEquals(PSSBoolVal.FALSE, value("n4 in {m4, p2}"));
		assertEquals(PSSBoolVal.TRUE, value("(n4 + x8) in {4'hC, 8'hFC}"));
		assertEquals(PSSBoolVal.FALSE, value("(n4 + x8) in {4'hC}"));
	}

	/**
	 * An item that is not of an integer type, or a map literal on the right: eval. With
	 * c = RED (0) and n4 = 4, eval compares 4 with 0 and -4 and gives false, where the
	 * integer items alone at their common type bit[4] would give m4 = -4 as 4, true.
	 */
	@Test
	void inOverAListWithAnItemOfAnotherTypeIsEval() {
		color("GREEN");
		f.set("n4", 4);
		assertAsEval("n4 in {c}");
		assertAsEval("n4 in {c, m4}");
		assertAsEval("n4 in {4'h4 : 4'h1}");
		assertAsEval("n4 in {{4'h4}}");
		color("RED");
		assertEquals(PSSBoolVal.FALSE, value("n4 in {c, m4}"));
		assertEquals(PSSBoolVal.FALSE, value("n4 in {m4, c}"));
		assertAsEval("n4 in {c, m4}");
	}

	/**
	 * Over a field of an array of int[4] (elements -4, 0, 0): the left side at bit[4], the
	 * larger type, and the element -4 converted to it, 12. With a wider left side,
	 * x8 = 28 (0001_1100), the type is bit[8], where the element -4 is 12: false; at the
	 * element type int[4], x8 would be -4: true.
	 */
	@Test
	void inOverAnArrayFieldUsesTheElementType() {
		((PSSArrayInst) f.field("ar4")).elements().get(0).assign(new PSSIntVal(-4));
		f.set("n4", 12);
		assertEquals(PSSBoolVal.TRUE, value("n4 in ar4"));
		assertEquals(PSSBoolVal.FALSE, eval("n4 in ar4"));
		f.set("x8", 28);
		assertEquals(PSSBoolVal.FALSE, value("x8 in ar4"));
		assertEquals(PSSBoolVal.FALSE, eval("x8 in ar4"));
	}

	/**
	 * Over a list of bit[8]: the left side at bit[8], the larger type, from the bits of
	 * int[3]: i3 = -1 is 7, in {7}; against {255} it is false, where at the left type
	 * int[3] the element 255 would be -1: true.
	 */
	@Test
	void inOverACollectionUsesTheElementType() {
		PSSListInst l8 = (PSSListInst) f.field("l8");
		l8.pushBack(new PSSIntVal(7));
		assertEquals(PSSBoolVal.TRUE, value("i3 in l8"));
		assertEquals(PSSBoolVal.TRUE, eval("i3 in l8"));
		l8.pushBack(new PSSIntVal(255));
		l8.delete(0);
		assertEquals(PSSBoolVal.FALSE, value("i3 in l8"));
		assertEquals(PSSBoolVal.FALSE, value("n4 in s5"));
		((PSSSetInst) f.field("s5")).insert(new PSSIntVal(15));
		assertEquals(PSSBoolVal.TRUE, value("n4 in s5"));
	}

	// --- value list and map literals

	/** PSS 3.1 Sections 4.8.2, 8.7.2: an element is typed against the element type. */
	@Test
	void aValueListElementIsTypedAgainstTheElementType() {
		PSSModel list4 = new PSSListModel(bit(4));
		PSSModel list8 = new PSSListModel(bit(8));
		assertEquals(List.of(BigInteger.valueOf(3)), values(assign("{(a4 + b4) >> 1}", list4)));
		assertEquals(List.of(BigInteger.valueOf(11)), values(assign("{(a4 + b4) >> 1}", list8)));
		assertEquals(List.of(BigInteger.valueOf(3)), values(value("{(a4 + b4) >> 1}")));
		assertEquals(PSSExprType.NONE, TypedFixture.expr("{(a4 + b4) >> 1}").selfType(f.root));
	}

	/**
	 * A key is typed against the key type and a value against the value type: n4 + 4'h1
	 * is 16 at bit[8] and 0 at bit[4].
	 */
	@Test
	void aMapKeyAndValueAreTypedAgainstTheMapType() {
		PSSModel map = new PSSMapModel(bit(8), INT);
		PSSMapVal typed = (PSSMapVal) assign("{n4 + 4'h1 : 7}", map);
		PSSMapVal self = (PSSMapVal) value("{n4 + 4'h1 : 7}");
		assertEquals(List.of(BigInteger.valueOf(16)), keys(typed));
		assertEquals(List.of(BigInteger.valueOf(7)), mapValues(typed));
		assertEquals(List.of(BigInteger.ZERO), keys(self));
		PSSMapVal narrow_key = (PSSMapVal) assign("{n4 + 4'h1 : n4 + 4'h1}", new PSSMapModel(bit(4), bit(8)));
		assertEquals(List.of(BigInteger.ZERO), keys(narrow_key));
		assertEquals(List.of(BigInteger.valueOf(16)), mapValues(narrow_key));
		PSSMapVal narrow_value = (PSSMapVal) assign("{n4 + 4'h1 : n4 + 4'h1}", new PSSMapModel(bit(8), bit(4)));
		assertEquals(List.of(BigInteger.valueOf(16)), keys(narrow_value));
		assertEquals(List.of(BigInteger.ZERO), mapValues(narrow_value));
		PSSMapVal both = (PSSMapVal) value("{n4 + 4'h1 : n4 + 4'h1}");
		assertEquals(List.of(BigInteger.ZERO), mapValues(both));
	}

	private static List<BigInteger> values(PSSVal list) {
		List<BigInteger> res = new ArrayList<BigInteger>();
		for (PSSVal v : ((pssgen.value.PSSListVal) list).getValList())
			res.add(v.toBigInteger());
		return res;
	}

	private static List<BigInteger> keys(PSSMapVal map) {
		List<BigInteger> res = new ArrayList<BigInteger>();
		for (Map.Entry<PSSVal, PSSVal> e : map.entriesInOrder())
			res.add(e.getKey().toBigInteger());
		return res;
	}

	private static List<BigInteger> mapValues(PSSMapVal map) {
		List<BigInteger> res = new ArrayList<BigInteger>();
		for (Map.Entry<PSSVal, PSSVal> e : map.entriesInOrder())
			res.add(e.getValue().toBigInteger());
		return res;
	}

	// --- leaves

	@Test
	void aLeafIsItsValueConvertedToP() {
		f.set("i3", -1);
		assertInt(7, TypedFixture.expr("i3").evalAt(f.root, PSSExprType.of(8, false)), "int[3] -1 at bit[8]");
		assertInt(-1, TypedFixture.expr("i3").evalAt(f.root, PSSExprType.of(8, true)), "int[3] -1 at int[8]");
		// No rule of Table 22 or Section 8.7.2 converts an unsigned operand to a signed
		// type (a signed type is propagated only to operands that are all signed; a shift
		// amount and a cast operand are not converted to the type of the node; 8.7.2 keeps
		// the signedness of the source); a p chosen by the caller keeps the value of the
		// unsigned operand.
		assertInt(15, TypedFixture.expr("n4").evalAt(f.root, PSSExprType.of(8, true)), "bit[4] 15 at int[8]");
		assertInt(-1, TypedFixture.expr("n4").evalAt(f.root, PSSExprType.of(4, true)), "bit[4] 15 at int[4]");
		assertInt(15, TypedFixture.expr("xa[7:4]").evalAt(f.root, PSSExprType.of(8, false)), "bit[4] 15 at bit[8]");
		assertInt(-1, TypedFixture.expr("xa[7:4]").evalAt(f.root, PSSExprType.of(4, true)), "bit[4] 15 at int[4]");
	}

	/** A bit-select is a bit[1] value: n4 = 0100. */
	@Test
	void aBitSelectIsItsBitAtP() {
		f.set("n4", 4);
		assertInt(1, TypedFixture.expr("n4[2]").evalAt(f.root, PSSExprType.of(8, false)), "n4[2] at bit[8]");
		assertInt(0, TypedFixture.expr("n4[1]").evalAt(f.root, PSSExprType.of(8, false)), "n4[1] at bit[8]");
		assertInt(0, value("n4[2] + 4'hF"), "(1 + 15) at bit[4]");
		assertInt(16, value("n4[2] + 8'hF"), "(1 + 15) at bit[8]");
	}

	/** A call of cf that counts its evaluations. */
	private static final class CountingCall extends PSSFunctionCallExpression {
		int calls;

		CountingCall(long arg) {
			super(null, "cf",
				new ArrayList<PSSExpression>(List.of(new PSSPrimaryExpression(new PSSIntVal(BigInteger.valueOf(arg))))),
				PSSScope.Context.EXEC_BLOCK);
		}

		@Override
		public PSSVal eval(PSSInst var) {
			calls++;
			return super.eval(var);
		}
	}

	/** A call is its value, of the return type bit[16], converted to p; it is made once. */
	@Test
	void aCallIsItsValueAtPMadeOnce() {
		CountingCall call = new CountingCall(0xFFFF);
		assertEquals(PSSExprType.of(16, false), call.selfType(f.root));
		assertEquals(0, call.calls);
		assertInt(-1, call.evalAt(f.root, PSSExprType.of(16, true)), "bit[16] 0xFFFF at int[16]");
		assertEquals(1, call.calls);
		assertInt(0xFFFF, call.evalAt(f.root, PSSExprType.of(20, true)), "bit[16] 0xFFFF at int[20]");
		assertEquals(2, call.calls);
		PSSExpression sum = new PSSAddExpression(call, new PSSPrimaryExpression(new PSSIntVal(1)));
		assertInt(0x10000, PSSTyped.value(sum, f.root), "0xFFFF + 1 at bit[65]");
		assertEquals(3, call.calls);
	}
}
