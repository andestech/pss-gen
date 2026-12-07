package pssgen.inst;

import static org.junit.jupiter.api.Assertions.*;

import java.math.BigInteger;

import org.junit.jupiter.api.Test;

import pssgen.expr.PSSExpression;
import pssgen.expr.PSSPrimaryExpression;
import pssgen.model.PSSArrayModel;
import pssgen.model.PSSBoolModel;
import pssgen.model.PSSDataTypeModel;
import pssgen.model.PSSEnumModel;
import pssgen.model.PSSFloatTypeModel;
import pssgen.model.PSSIntModel;
import pssgen.model.PSSListModel;
import pssgen.model.PSSMapModel;
import pssgen.model.PSSModel;
import pssgen.model.PSSRefModel;
import pssgen.model.PSSSetModel;
import pssgen.model.PSSStringModel;
import pssgen.value.PSSIntVal;
import pssgen.value.PSSListVal;

/**
 * A value stored into an integer instance is converted to its type (PSS 3.1 Section 8.7.2):
 * the low width bits, read as two's complement when the type is signed, at every width, 65
 * included.
 */
class PSSIntInstTest {

	private static final BigInteger TWO_64 = BigInteger.ONE.shiftLeft(64);
	private static final BigInteger TWO_65 = BigInteger.ONE.shiftLeft(65);

	private static BigInteger stored(int width, boolean sign, BigInteger val) {
		PSSIntInst i = new PSSIntInst("x", false, width, sign);
		i.assign(new PSSIntVal(val));
		return i.toVal().toBigInteger();
	}

	private static BigInteger stored(int width, boolean sign, long val) {
		return stored(width, sign, BigInteger.valueOf(val));
	}

	@Test
	void unsignedTargetsKeepTheLowBits() {
		assertEquals(BigInteger.valueOf(15), stored(4, false, 0x1F));
		assertEquals(BigInteger.valueOf(15), stored(4, false, -1));
		assertEquals(BigInteger.valueOf(200), stored(8, false, 200));
		assertEquals(BigInteger.valueOf(56), stored(8, false, -200));
		assertEquals(TWO_64.subtract(BigInteger.ONE), stored(64, false, -1));
	}

	@Test
	void signedTargetsReadTheLowBitsAsTwosComplement() {
		assertEquals(BigInteger.valueOf(-56), stored(8, true, 200));
		assertEquals(BigInteger.valueOf(-1), stored(8, true, 255));
		assertEquals(BigInteger.valueOf(127), stored(8, true, -129));
		assertEquals(BigInteger.valueOf(-128), stored(8, true, -128));
		assertEquals(BigInteger.valueOf(127), stored(8, true, 127));
		assertEquals(BigInteger.valueOf(-1), stored(4, true, 15));
		assertEquals(BigInteger.valueOf(-4), stored(4, true, 12));
		assertEquals(BigInteger.valueOf(-1), stored(1, true, 1));
	}

	@Test
	void sixtyFiveBitTargetsAreConvertedToo() {
		assertEquals(TWO_64.negate(), stored(65, true, TWO_64));
		assertEquals(TWO_64.subtract(BigInteger.ONE), stored(65, true, TWO_64.subtract(BigInteger.ONE)));
		assertEquals(TWO_64.negate(), stored(65, true, TWO_64.negate()));
		assertEquals(BigInteger.valueOf(-1), stored(65, true, TWO_65.subtract(BigInteger.ONE)));
		assertEquals(TWO_65.subtract(BigInteger.ONE), stored(65, false, BigInteger.valueOf(-1)));
		assertEquals(TWO_65.subtract(BigInteger.ONE), stored(65, false, TWO_65.subtract(BigInteger.ONE)));
		assertEquals(BigInteger.ZERO, stored(65, false, TWO_65));
	}

	@Test
	void wideTargetsKeepValuesInTheirRange() {
		BigInteger big = BigInteger.ONE.shiftLeft(100).add(BigInteger.valueOf(7));
		assertEquals(big, stored(128, false, big));
		assertEquals(big.negate(), stored(128, true, big.negate()));
		assertEquals(BigInteger.ONE.shiftLeft(128).subtract(BigInteger.ONE), stored(128, false, BigInteger.valueOf(-1)));
	}

	@Test
	void aTargetOfWidthZeroHoldsZero() {
		assertEquals(BigInteger.ZERO, stored(0, false, 5));
		assertEquals(BigInteger.ZERO, stored(0, true, 5));
		assertEquals(BigInteger.ZERO, stored(0, true, -1));
	}

	@Test
	void convertKeepsAValueInTheRangeOfTheTarget() {
		BigInteger v = BigInteger.valueOf(-128);
		assertSame(v, PSSIntInst.convert(v, 8, true));
		BigInteger u = BigInteger.valueOf(255);
		assertSame(u, PSSIntInst.convert(u, 8, false));
	}

	@Test
	void aBitSelectSetsABitOfTheTwosComplementValue() {
		PSSIntInst i = new PSSIntInst("x", false, 8, true);
		i.indexOf(new PSSIntVal(7)).assign(new PSSIntVal(1));
		assertEquals(BigInteger.valueOf(-128), i.toVal().toBigInteger());
		i.assign(new PSSIntVal(-1));
		i.indexOf(new PSSIntVal(7)).assign(new PSSIntVal(0));
		assertEquals(BigInteger.valueOf(127), i.toVal().toBigInteger());
	}

	@Test
	void sumAndSizeAreSignedInt() {
		PSSArrayInst a = new PSSArrayInst("a", new PSSArrayModel(new PSSIntModel(65, true),
				new PSSPrimaryExpression(new PSSIntVal(2))), false);
		a.indexOf(new PSSIntVal(0)).assign(new PSSIntVal(-3));
		a.indexOf(new PSSIntVal(1)).assign(new PSSIntVal(1));
		PSSIntInst sum = a.sum();
		assertEquals(BigInteger.valueOf(-2), sum.toVal().toBigInteger());
		assertTrue(((PSSIntModel) sum.toVal().getTypeModel()).isSigned());
		assertTrue(((PSSIntModel) a.size().toVal().getTypeModel()).isSigned());

		PSSArrayInst w = new PSSArrayInst("w", new PSSArrayModel(new PSSIntModel(32, false),
				new PSSPrimaryExpression(new PSSIntVal(2))), false);
		w.indexOf(new PSSIntVal(0)).assign(new PSSIntVal(BigInteger.valueOf(0xFFFF_FFFFL)));
		w.indexOf(new PSSIntVal(1)).assign(new PSSIntVal(1));
		assertEquals(BigInteger.ZERO, w.sum().toVal().toBigInteger());

		PSSArrayInst b = new PSSArrayInst("b", new PSSArrayModel(new PSSIntModel(70, false),
				new PSSPrimaryExpression(new PSSIntVal(2))), false);
		b.indexOf(new PSSIntVal(0)).assign(new PSSIntVal(TWO_64));
		b.indexOf(new PSSIntVal(1)).assign(new PSSIntVal(5));
		assertEquals(BigInteger.valueOf(5), b.sum().toVal().toBigInteger());
	}

	@Test
	void anIntegerMapKeyIsHeldAsTheKeyTypeHoldsIt() {
		PSSMapInst m = new PSSMapInst("m", new PSSMapModel(new PSSIntModel(4, false), new PSSIntModel(65, true)));
		m.insert(new PSSIntVal(0x1F), new PSSIntVal(7));
		assertTrue(m.holds(new PSSIntVal(15)));
		assertEquals(BigInteger.valueOf(7), m.indexOf(new PSSIntVal(15)).toVal().toBigInteger());
		assertEquals(BigInteger.ONE, m.size().toVal().toBigInteger());
		m.delete(new PSSIntVal(0x0F));
		assertFalse(m.holds(new PSSIntVal(0x1F)));
	}

	@Test
	void aKeyOfAnotherTypeReachesTheKeyItIsHeldAs() {
		PSSMapInst m = new PSSMapInst("m", new PSSMapModel(new PSSIntModel(4, false), new PSSIntModel(65, true)));
		m.insert(new PSSIntVal(15), new PSSIntVal(7));
		assertTrue(m.holds(new PSSIntVal(0x1F)));
		assertEquals(BigInteger.valueOf(7), m.indexOf(new PSSIntVal(0x1F)).toVal().toBigInteger());
		assertEquals(BigInteger.ONE, m.size().toVal().toBigInteger());
		assertEquals(BigInteger.valueOf(7), m.delete(new PSSIntVal(0x1F)).toVal().toBigInteger());
		assertEquals(BigInteger.ZERO, m.size().toVal().toBigInteger());
		assertFalse(m.holds(new PSSIntVal(15)));
	}

	@Test
	void aSignedKeyAndElementAreHeldAsTheirTypeHoldsThem() {
		PSSMapInst m = new PSSMapInst("m", new PSSMapModel(new PSSIntModel(4, true), new PSSIntModel(65, true)));
		m.insert(new PSSIntVal(15), new PSSIntVal(5));
		assertTrue(m.holds(new PSSIntVal(-1)));
		assertEquals(BigInteger.valueOf(5), m.indexOf(new PSSIntVal(-1)).toVal().toBigInteger());

		PSSSetInst s = new PSSSetInst("s", new PSSSetModel(new PSSIntModel(4, true)));
		s.insert(new PSSIntVal(15));
		s.delete(new PSSIntVal(-1));
		assertEquals(BigInteger.ZERO, ((PSSIntInst) s.size()).toVal().toBigInteger());
	}

	@Test
	void anInstanceThatHoldsValuesAsGivenKeepsThem() {
		PSSIntInst i = new PSSIntInst("x", false, 65, true);
		i.holdValuesAsGiven();
		i.assign(new PSSIntVal(TWO_64));
		assertEquals(TWO_64, i.toVal().toBigInteger());

		PSSListInst l = new PSSListInst("l", new PSSListModel(new PSSIntModel(4, true)));
		l.holdValuesAsGiven();
		PSSListVal v = PSSListVal.ofElementDataType(new PSSIntModel(65, true));
		v.add(new PSSIntVal(15));
		l.assign(v);
		assertEquals(BigInteger.valueOf(15), l.indexOf(new PSSIntVal(0)).toVal().toBigInteger());

		PSSMapInst m = new PSSMapInst("m", new PSSMapModel(new PSSIntModel(4, true), new PSSIntModel(4, true)));
		m.holdValuesAsGiven();
		m.insert(new PSSIntVal(15), new PSSIntVal(15));
		m.insert(new PSSIntVal(-1), new PSSIntVal(1));
		assertEquals(BigInteger.valueOf(2), m.size().toVal().toBigInteger());
		assertEquals(BigInteger.valueOf(15), m.indexOf(new PSSIntVal(15)).toVal().toBigInteger());

		PSSSetInst s = new PSSSetInst("s", new PSSSetModel(new PSSIntModel(4, true)));
		s.holdValuesAsGiven();
		s.insert(new PSSIntVal(15));
		s.insert(new PSSIntVal(-1));
		assertEquals(BigInteger.valueOf(2), ((PSSIntInst) s.size()).toVal().toBigInteger());
	}

	@Test
	void aReferenceOfADeclaredAggregateTypeConvertsTheElements() {
		PSSRefInst r = new PSSRefModel(new PSSListModel(new PSSIntModel(8, false))).declInst("p", false);
		PSSListVal v = PSSListVal.ofElementDataType(new PSSIntModel(65, true));
		v.add(new PSSIntVal(300));
		r.assign(v);
		assertEquals(BigInteger.valueOf(44), r.getReference().indexOf(new PSSIntVal(0)).toVal().toBigInteger());
	}

	@Test
	void aReferenceOfACollectionTypeOfAnotherElementTypeHoldsTheValueAsGiven() {
		// the element type is not used, so a type PSSGen does not support is not reported
		PSSRefInst r = new PSSRefModel(new PSSListModel(new PSSFloatTypeModel(null, "float32", "float32"))).declInst("p",
				false);
		PSSListVal v = PSSListVal.ofElementDataType(new PSSIntModel(65, true));
		v.add(new PSSIntVal(1));
		v.add(new PSSIntVal(2));
		r.assign(v);
		assertEquals(BigInteger.valueOf(2), r.getReference().indexOf(new PSSIntVal(1)).toVal().toBigInteger());
	}

	/** A size that names a constant: an expression kind that is not a literal or an operator. */
	private static final PSSExpression NAMED = new PSSExpression() {
		@Override
		public String getText() {
			return "N";
		}
	};

	private static PSSArrayModel array(PSSModel elem, boolean named) {
		return new PSSArrayModel(elem, named ? NAMED : new PSSPrimaryExpression(new PSSIntVal(3)));
	}

	@Test
	void aTypeWithAnArrayTypeOfANamedSizeAnywhereGetsNoTemporaryOfItsOwn() {
		PSSModel i8 = new PSSIntModel(8, true);
		assertTrue(PSSRefInst.typedTemporary(array(i8, false)));
		assertTrue(PSSRefInst.typedTemporary(array(array(i8, false), false)));
		assertTrue(PSSRefInst.typedTemporary(new PSSListModel(array(i8, false))));
		assertTrue(PSSRefInst.typedTemporary(new PSSMapModel(i8, array(i8, false))));
		assertFalse(PSSRefInst.typedTemporary(array(i8, true)));
		assertFalse(PSSRefInst.typedTemporary(array(array(i8, false), true)));
		assertFalse(PSSRefInst.typedTemporary(array(array(i8, true), false)));
		assertFalse(PSSRefInst.typedTemporary(new PSSListModel(array(i8, true))));
		assertFalse(PSSRefInst.typedTemporary(new PSSMapModel(i8, array(i8, true))));
		assertFalse(PSSRefInst.typedTemporary(new PSSMapModel(array(i8, true), i8)));
		assertFalse(PSSRefInst.typedTemporary(new PSSListModel(new PSSListModel(array(i8, true)))));
		assertFalse(PSSRefInst.typedTemporary(i8));
		assertTrue(PSSRefInst.typedTemporary(new PSSSetModel(i8)));
	}

	@Test
	void aSetTypeGetsATemporaryOfItsOwnOnlyWhereASetInstanceTakesALiteral() {
		PSSModel i8 = new PSSIntModel(8, true);
		PSSModel s = new PSSSetModel(i8);
		assertTrue(PSSRefInst.typedTemporary(s));
		assertTrue(PSSRefInst.typedTemporary(new PSSListModel(s)));
		assertTrue(PSSRefInst.typedTemporary(new PSSListModel(new PSSListModel(s))));
		assertTrue(PSSRefInst.typedTemporary(new PSSMapModel(i8, s)));
		assertTrue(PSSRefInst.typedTemporary(new PSSListModel(new PSSMapModel(i8, s))));
		assertFalse(PSSRefInst.typedTemporary(new PSSSetModel(s)));
		assertFalse(PSSRefInst.typedTemporary(new PSSSetModel(new PSSListModel(i8))));
		assertFalse(PSSRefInst.typedTemporary(new PSSSetModel(array(i8, false))));
		assertFalse(PSSRefInst.typedTemporary(array(s, false)));
		assertFalse(PSSRefInst.typedTemporary(new PSSMapModel(s, i8)));
		assertFalse(PSSRefInst.typedTemporary(new PSSMapModel(i8, new PSSListModel(s))));
		assertFalse(PSSRefInst.typedTemporary(new PSSMapModel(i8, new PSSMapModel(i8, s))));
		assertFalse(PSSRefInst.typedTemporary(array(new PSSMapModel(i8, s), false)));
	}

	@Test
	void aCollectionOfEnumerationItemsGetsATemporaryOfItsOwnType() {
		PSSModel scope = new PSSModel("") {
			@Override
			public PSSModel findDeclaration(String id) {
				return id.equals("e_t") ? new PSSEnumModel("e_t") : id.equals("s_t") ? new PSSStringModel() : null;
			}
		};
		// an element type of an enumeration is given by its name
		PSSModel e = new PSSDataTypeModel(scope, "e_t");
		assertTrue(PSSRefInst.typedTemporary(array(e, false)));
		assertTrue(PSSRefInst.typedTemporary(new PSSListModel(e)));
		assertTrue(PSSRefInst.typedTemporary(new PSSMapModel(e, array(e, false))));
		assertFalse(PSSRefInst.typedTemporary(array(e, true)));
		assertFalse(PSSRefInst.typedTemporary(array(new PSSDataTypeModel(scope, "s_t"), false)));
		assertTrue(PSSRefInst.typedTemporary(new PSSListModel(new PSSStringModel())));
		assertTrue(PSSRefInst.typedTemporary(new PSSListModel(new PSSBoolModel())));
		assertTrue(PSSRefInst.typedTemporary(new PSSSetModel(new PSSStringModel())));
	}

	@Test
	void onlyATypeWithAnArrayTypeHasItsSizesChecked() {
		PSSModel i8 = new PSSIntModel(8, true);
		assertTrue(PSSRefInst.holdsArray(array(i8, false)));
		assertTrue(PSSRefInst.holdsArray(new PSSListModel(array(i8, false))));
		assertTrue(PSSRefInst.holdsArray(new PSSMapModel(i8, array(i8, false))));
		assertTrue(PSSRefInst.holdsArray(new PSSMapModel(array(i8, false), i8)));
		assertFalse(PSSRefInst.holdsArray(new PSSListModel(i8)));
		assertFalse(PSSRefInst.holdsArray(new PSSMapModel(i8, new PSSListModel(i8))));
	}

	@Test
	void aValueOfANamedSizeArrayTypeIsHeldAsGiven() {
		PSSRefInst r = new PSSRefModel(array(new PSSIntModel(8, true), true)).declInst("p", false);
		PSSListVal v = PSSListVal.ofElementDataType(new PSSIntModel(65, true));
		v.add(new PSSIntVal(200));
		v.add(new PSSIntVal(1));
		r.assign(v);
		assertEquals(BigInteger.valueOf(200), r.getReference().indexOf(new PSSIntVal(0)).toVal().toBigInteger());
		assertEquals(2, ((PSSListVal) r.toVal().getInst().toVal()).size());
	}

	@Test
	void anIntegerSetElementIsHeldAsTheElementTypeHoldsIt() {
		PSSSetInst s = new PSSSetInst("s", new PSSSetModel(new PSSIntModel(4, false)));
		s.insert(new PSSIntVal(15));
		s.insert(new PSSIntVal(0x1F));
		assertEquals(BigInteger.ONE, ((PSSIntInst) s.size()).toVal().toBigInteger());
		s.delete(new PSSIntVal(0x1F));
		assertEquals(BigInteger.ZERO, ((PSSIntInst) s.size()).toVal().toBigInteger());
	}
}
