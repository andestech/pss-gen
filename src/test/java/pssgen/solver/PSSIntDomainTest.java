package pssgen.solver;

import static org.junit.jupiter.api.Assertions.*;

import java.math.BigInteger;
import java.util.Arrays;

import org.junit.jupiter.api.Test;

import pssgen.util.PSSLog;
import pssgen.util.PSSRandom;
import pssgen.value.PSSBoolVal;
import pssgen.value.PSSIntVal;
import pssgen.value.PSSRangeVal;
import pssgen.value.PSSVal;

/**
 * Characterization of PSSIntDomain. A domain is a list of values and ranges in
 * insertion order; getText() shows that list as it is.
 */
class PSSIntDomainTest {

	private static PSSVal r(long min, long max) {
		return new PSSRangeVal(BigInteger.valueOf(min), BigInteger.valueOf(max));
	}

	private static PSSVal v(long x) {
		return new PSSIntVal(BigInteger.valueOf(x));
	}

	private static PSSIntDomain dom(PSSVal... items) {
		PSSIntDomain d = new PSSIntDomain();
		for (PSSVal item : items) {
			d.addVal(item);
		}
		return d;
	}

	@Test
	void fullDomainOfWidthAndSign() {
		assertEquals("{0..255}", new PSSIntDomain(8, false).getText());
		assertEquals("{-128..127}", new PSSIntDomain(8, true).getText());
		assertEquals("{}", new PSSIntDomain().getText());
		assertTrue(new PSSIntDomain().isEmpty());
	}

	private static boolean has(PSSIntDomain d, long x) {
		return d.InRange(v(x)) == PSSBoolVal.TRUE;
	}

	/** bitsOf reads a signed value by its bits; signedOf is its inverse. */
	@Test
	void bitsOfAndSignedOfMoveTheNegativeValues() {
		PSSIntDomain all = new PSSIntDomain(8, true).bitsOf(8);
		assertTrue(has(all, 0) && has(all, 127) && has(all, 128) && has(all, 255));
		assertFalse(has(all, -1) || has(all, 256));
		assertEquals("{255}", dom(v(-1)).bitsOf(8).getText());
		assertEquals("{5}", dom(v(5)).bitsOf(8).getText());
		assertEquals("{-1}", dom(v(255)).signedOf(8).getText());
		assertEquals("{5}", dom(v(5)).signedOf(8).getText());
		assertTrue(dom(v(256)).signedOf(8).isEmpty());
		assertTrue(dom(v(-1)).signedOf(8).isEmpty());
		PSSIntDomain split = dom(r(100, 200)).signedOf(8);
		assertTrue(has(split, 100) && has(split, 127) && has(split, -128) && has(split, -56));
		assertFalse(has(split, 128) || has(split, -55) || has(split, 99));
		PSSIntDomain back = dom(r(-3, 2)).bitsOf(8).signedOf(8);
		for (long x = -3; x <= 2; x++)
			assertTrue(has(back, x), Long.toString(x));
		assertFalse(has(back, 3) || has(back, -4));
	}

	@Test
	void joinIsThePairwiseIntersection() {
		PSSIntDomain d = dom(r(0, 10), r(20, 30)).join(dom(r(5, 25), v(28)));
		assertEquals("{5..10, 20..25, 28}", d.getText());
	}

	@Test
	void joinKeepsDuplicates() {
		assertEquals("{3, 3}", dom(r(0, 5), r(3, 9)).join(dom(v(3))).getText());
	}

	@Test
	void unionConcatenatesWithoutMerging() {
		assertEquals("{7, 0..5, 3..9}", dom(r(0, 5), r(3, 9)).union(dom(v(7))).getText());
	}

	@Test
	void notEqualSplitsARange() {
		assertEquals("{0..4, 6..9}", dom(r(0, 9)).reduceDomainNotEqual(v(5)).getText());
		assertEquals("{1..9}", dom(r(0, 9)).reduceDomainNotEqual(v(0)).getText());
		assertEquals("{0..8}", dom(r(0, 9)).reduceDomainNotEqual(v(9)).getText());
		assertEquals("{0..9}", dom(r(0, 9)).reduceDomainNotEqual(v(10)).getText());
		assertEquals("{4}", dom(v(3), v(4)).reduceDomainNotEqual(v(3)).getText());
	}

	@Test
	void notEqualOnATwoValueRangeLeavesSingleValueRanges() {
		assertEquals("{1..1}", dom(r(0, 1)).reduceDomainNotEqual(v(0)).getText());
	}

	@Test
	void equalKeepsTheValueWhenInRange() {
		assertEquals("{5}", dom(r(0, 9)).reduceDomainEqual(v(5)).getText());
		assertTrue(dom(r(0, 9)).reduceDomainEqual(v(10)).isEmpty());
	}

	@Test
	void inIsJoinWithTheList() {
		PSSIntDomain d = dom(r(0, 9)).reduceDomainIn(Arrays.asList(v(3), r(7, 12)));
		assertEquals("{3, 7..9}", d.getText());
	}

	@Test
	void lessAndGreater() {
		assertEquals("{0..4}", dom(r(0, 9)).reduceDomainLessThan(v(5)).getText());
		assertEquals("{0..5}", dom(r(0, 9)).reduceDomainLessEqual(v(5)).getText());
		assertEquals("{6..9}", dom(r(0, 9)).reduceDomainGreaterThan(v(5)).getText());
		assertEquals("{5..9}", dom(r(0, 9)).reduceDomainGreaterEqual(v(5)).getText());
		assertEquals("{0}", dom(r(0, 9)).reduceDomainLessEqual(v(0)).getText());
	}

	/**
	 * reduceDomainLessThan carries "TODO: will this subtraction underflow?". Values are
	 * BigIntegers, so val - 1 does not wrap: below the minimum the domain is empty.
	 */
	@Test
	void todoUnderflowLessThanTheMinimumIsEmpty() {
		assertTrue(new PSSIntDomain(8, false).reduceDomainLessThan(v(0)).isEmpty());
		BigInteger min65 = BigInteger.ONE.shiftLeft(64).negate();
		assertTrue(new PSSIntDomain(65, true).reduceDomainLessThan(new PSSIntVal(min65)).isEmpty());
	}

	/**
	 * reduceDomainGreaterThan carries "TODO: will this addition overflow?". val + 1 is
	 * a BigInteger sum, so above the maximum the domain is empty.
	 */
	@Test
	void todoOverflowGreaterThanTheMaximumIsEmpty() {
		assertTrue(new PSSIntDomain(8, false).reduceDomainGreaterThan(v(255)).isEmpty());
		BigInteger max65 = BigInteger.ONE.shiftLeft(64).subtract(BigInteger.ONE);
		assertTrue(new PSSIntDomain(65, true).reduceDomainGreaterThan(new PSSIntVal(max65)).isEmpty());
	}

	@Test
	void minAndMaxOfTheFirstRange() {
		assertEquals(v(-128), new PSSIntDomain(8, true).getMin());
		assertEquals(v(127), new PSSIntDomain(8, true).getMax());
		assertEquals(v(2), dom(r(2, 9), v(5)).getMin());
		assertEquals(v(9), dom(r(2, 9), v(5)).getMax());
		assertNull(new PSSIntDomain().getMin());
	}

	@Test
	void inRange() {
		assertTrue(dom(r(0, 3), v(7)).InRange(v(7)).toBool());
		assertFalse(dom(r(0, 3), v(7)).InRange(v(5)).toBool());
	}

	private static PSSRandom seeded(long seed) {
		PSSRandom random = new PSSRandom(new PSSLog(System.out));
		random.initRandom(seed);
		return random;
	}

	private static long bits(PSSVal val, int width, int msb, int lsb) {
		BigInteger u = val.toBigInteger().and(BigInteger.ONE.shiftLeft(width).subtract(BigInteger.ONE));
		return u.shiftRight(lsb).and(BigInteger.ONE.shiftLeft(msb - lsb + 1).subtract(BigInteger.ONE)).longValue();
	}

	@Test
	void selectedBitsAreShownAfterTheElements() {
		PSSIntDomain d = new PSSIntDomain(8, false).withSelect(8, false, 7, 4, dom(v(3)));
		assertEquals("{0..255} [7:4] in {3}", d.getText());
		assertEquals("{0..255} [7:4] in {3} [0] in {1}", d.withSelect(8, false, 0, 0, dom(v(1))).getText());
		assertTrue(d.hasSelects());
		assertFalse(new PSSIntDomain(8, false).hasSelects());
	}

	@Test
	void selectedBitsLeaveTheElementsAsTheyAre() {
		PSSIntDomain d = new PSSIntDomain(8, false).withSelect(8, false, 7, 4, dom(v(3)));
		assertTrue(d.InRange(v(0)).toBool());
		assertEquals("{0..255}", d.reduceDomainLessEqual(v(255)).getText());
	}

	@Test
	void randomDrawsAValueWithTheSelectedBits() {
		PSSIntDomain d = new PSSIntDomain(8, false).withSelect(8, false, 7, 4, dom(v(3), r(9, 10)))
				.withSelect(8, false, 0, 0, dom(v(1)));
		PSSRandom random = seeded(1);
		boolean other_bits = false;
		for (int i = 0; i < 100; i++) {
			PSSVal val = d.random(random);
			long high = bits(val, 8, 7, 4);
			assertTrue(high == 3 || high == 9 || high == 10, val.getText());
			assertEquals(1, bits(val, 8, 0, 0), val.getText());
			other_bits |= bits(val, 8, 3, 1) != 0;
		}
		assertTrue(other_bits);
	}

	@Test
	void randomKeepsASignedValueInItsWidth() {
		PSSIntDomain d = new PSSIntDomain(8, true).withSelect(8, true, 7, 6, dom(v(3)));
		PSSRandom random = seeded(2);
		for (int i = 0; i < 50; i++) {
			long val = d.random(random).toBigInteger().longValue();
			assertTrue(-64 <= val && val <= -1, "" + val);
		}
	}

	@Test
	void randomDrawsFromTheElementsThatHaveTheSelectedBits() {
		// Clearing the 12 low bits of an element of the lower half gives 0x80000000, which is
		// no element; 0x80001000 is the only element that has them clear.
		PSSIntDomain d = dom(r(0x80000800L, 0x800017FFL)).withSelect(64, false, 11, 0, dom(v(0)));
		PSSRandom random = seeded(3);
		for (int i = 0; i < 50; i++) {
			PSSVal val = d.random(random);
			assertEquals("2147487744", val.getText());
		}
	}

	@Test
	void randomWithoutSuchAnElementIsAValueOfTheElements() {
		PSSIntDomain d = dom(r(1, 15)).withSelect(8, false, 3, 0, dom(v(0)));
		PSSVal val = d.random(seeded(4));
		assertTrue(d.InRange(val).toBool(), val.getText());
	}

	@Test
	void joinMergesTheValuesOfTheSameSelectedBits() {
		PSSIntDomain full = new PSSIntDomain(8, false);
		PSSIntDomain a = full.withSelect(8, false, 7, 4, dom(r(2, 9)));
		PSSIntDomain b = dom(r(0, 100)).withSelect(8, false, 7, 4, dom(r(5, 15)));
		assertEquals("{0..100} [7:4] in {5..9}", a.join(b).getText());
		assertEquals("{0..255} [7:4] in {2..9} [3:0] in {6}",
				a.join(full.withSelect(8, false, 3, 0, dom(v(6)))).getText());
		assertEquals("{0..100} [7:4] in {2..9}", a.join(dom(r(0, 100))).getText());
		assertEquals("{0..100} [7:4] in {2..9}", dom(r(0, 100)).join(a).getText());
	}

	@Test
	void joinIsEmptyWhenNoValueIsLeftForTheSelectedBits() {
		PSSIntDomain full = new PSSIntDomain(8, false);
		PSSIntDomain d = full.withSelect(8, false, 7, 4, dom(v(3))).join(full.withSelect(8, false, 7, 4, dom(v(4))));
		assertTrue(d.isEmpty());
		assertEquals("{}", d.getText());
	}

	@Test
	void aDomainOfSeveralElementsDrawsEachValueWithTheSameProbability() {
		// The value 0 is one of 17 values: drawn by element it would come in half of the draws.
		PSSIntDomain d = dom(v(0), r(100, 115));
		PSSRandom random = seeded(5);
		int plain = 0, even = 0;
		for (int i = 0; i < 1700; i++) {
			PSSVal val = d.random(random);
			assertTrue(d.InRange(val).toBool(), val.getText());
			plain += val.toBigInteger().signum() == 0 ? 1 : 0;
			val = d.evenly().random(random);
			assertTrue(d.InRange(val).toBool(), val.getText());
			even += val.toBigInteger().signum() == 0 ? 1 : 0;
		}
		assertTrue(plain > 50 && plain < 160, "" + plain);
		assertTrue(even > 50 && even < 160, "" + even);
	}

	@Test
	void aDomainOfSeveralElementsWeighsEachElementByItsValues() {
		// 1..3, 10 and 20..35 hold 3, 1 and 16 of the 20 values.
		PSSIntDomain d = dom(r(1, 3), v(10), r(20, 35));
		PSSRandom random = seeded(1234);
		int[] count = new int[3];
		int draws = 20000;
		for (int i = 0; i < draws; i++) {
			long x = d.random(random).toBigInteger().longValue();
			count[x <= 3 ? 0 : x == 10 ? 1 : 2]++;
		}
		double[] share = { 3 / 20.0, 1 / 20.0, 16 / 20.0 };
		for (int k = 0; k < 3; k++)
			assertEquals(share[k], (double) count[k] / draws, 0.01, "element " + k);
	}

	@Test
	void aValueOfTwoElementsIsCountedOnce() {
		PSSIntDomain d = dom(r(0, 1), r(1, 2), v(1));
		for (PSSIntDomain drawn : new PSSIntDomain[] { d, d.evenly() }) {
			PSSRandom random = seeded(6);
			int ones = 0;
			for (int i = 0; i < 900; i++)
				ones += drawn.random(random).toBigInteger().intValue() == 1 ? 1 : 0;
			assertTrue(ones > 230 && ones < 370, "" + ones);
		}
		assertEquals("{0..1, 1..2, 1}", d.getText());
	}

	/** A domain of one element draws its index and then a value of the element. */
	@Test
	void aDomainOfOneElementDrawsItsIndexFirst() {
		PSSIntDomain d = dom(r(10, 20));
		PSSRandom random = seeded(7), ref = seeded(7);
		for (int i = 0; i < 50; i++) {
			ref.nextInt(0, 0);
			assertEquals(ref.nextBigInteger(BigInteger.valueOf(10), BigInteger.valueOf(20)),
					d.random(random).toBigInteger());
		}
	}

	@Test
	void elementsDropsTheSelectedBits() {
		PSSIntDomain plain = dom(r(16, 31));
		assertSame(plain, plain.elements());
		assertEquals("{16..31}", plain.withSelect(8, false, 0, 0, dom(v(1))).elements().getText());
	}

	@Test
	void selectedBitsOfAnotherDomainAreAdded() {
		PSSIntDomain narrowed = dom(r(16, 31));
		PSSIntDomain selected = new PSSIntDomain(8, false).withSelect(8, false, 0, 0, dom(v(1)));
		assertEquals("{16..31} [0] in {1}", narrowed.withSelectsOf(selected).getText());
		assertSame(narrowed, narrowed.withSelectsOf(new PSSIntDomain(8, false)));
	}
}
