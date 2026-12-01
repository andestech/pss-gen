package pssgen.util;

import static org.junit.jupiter.api.Assertions.*;

import java.math.BigInteger;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import org.junit.jupiter.api.Test;

/** Characterization of PSSRandom. */
class PSSRandomTest {

	private final PSSRandom random = new PSSRandom(new PSSLog(System.out));

	private List<Integer> ints(long seed, int n) {
		random.initRandom(seed);
		List<Integer> l = new ArrayList<>();
		for (int i = 0; i < n; i++) {
			l.add(random.nextInt(0, 1000));
		}
		return l;
	}

	@Test
	void sameSeedSameSequence() {
		assertEquals(ints(42, 20), ints(42, 20));
		assertNotEquals(ints(42, 20), ints(43, 20));
		random.initRandom(7);
		assertEquals(7, random.getSeed());
	}

	@Test
	void streamIsJavaUtilRandom() {
		random.initRandom(1234);
		java.util.Random ref = new java.util.Random(1234);
		assertEquals(ref.nextInt(11) + 5, random.nextInt(5, 15));
		assertEquals(ref.nextInt(), random.nextInt());
	}

	@Test
	void everyDrawIsJavaUtilRandom() {
		for (long seed : new long[] { 0, 1, -1, 1234, Long.MAX_VALUE, Long.MIN_VALUE }) {
			random.initRandom(seed);
			java.util.Random ref = new java.util.Random(seed);
			for (int i = 0; i < 200; i++) {
				assertEquals(ref.nextInt(), random.nextInt());
				assertEquals(ref.nextInt(1000), random.nextInt(0, 999));
				assertEquals(new BigInteger(70, ref), random.nextBigInteger(70, false));
			}
			List<Integer> a = new ArrayList<>(List.of(0, 1, 2, 3, 4, 5, 6, 7, 8, 9));
			List<Integer> b = new ArrayList<>(a);
			Collections.shuffle(a, ref);
			Collections.shuffle(b, random.getRandomObj());
			assertEquals(a, b);
		}
	}

	@Test
	void restoreRepeatsTheDraws() {
		random.initRandom(11);
		random.nextInt();
		long at = random.state();
		List<Integer> first = new ArrayList<>();
		for (int i = 0; i < 50; i++)
			first.add(random.nextInt(0, 1 << 20));
		random.nextBigInteger(100, true);
		random.restore(at);
		List<Integer> again = new ArrayList<>();
		for (int i = 0; i < 50; i++)
			again.add(random.nextInt(0, 1 << 20));
		assertEquals(first, again);
	}

	@Test
	void nextIntIsInclusive() {
		random.initRandom(1);
		boolean lo = false, hi = false;
		for (int i = 0; i < 2000; i++) {
			int x = random.nextInt(3, 5);
			assertTrue(x >= 3 && x <= 5);
			lo |= x == 3;
			hi |= x == 5;
		}
		assertTrue(lo && hi);
	}

	@Test
	void nextBigIntegerRange() {
		random.initRandom(1);
		BigInteger a = BigInteger.valueOf(10), b = BigInteger.valueOf(20);
		for (int i = 0; i < 500; i++) {
			BigInteger x = random.nextBigInteger(b, a);
			assertTrue(x.compareTo(a) >= 0 && x.compareTo(b) <= 0, "reversed bounds are swapped");
		}
		assertEquals(a, random.nextBigInteger(a, a));
	}

	@Test
	void nextBigIntegerByWidth() {
		random.initRandom(1);
		for (int i = 0; i < 500; i++) {
			BigInteger u = random.nextBigInteger(4, false);
			BigInteger s = random.nextBigInteger(4, true);
			assertTrue(u.signum() >= 0 && u.intValue() <= 15);
			assertTrue(s.intValue() >= -8 && s.intValue() <= 7);
		}
	}

	@Test
	void scheduleIsAPermutation() {
		random.initRandom(5);
		List<Integer> s = random.nextSchedule(6);
		List<Integer> sorted = new ArrayList<>(s);
		Collections.sort(sorted);
		assertEquals(List.of(0, 1, 2, 3, 4, 5), sorted);
	}

	/** Chi-square of the counts of each order of size elements against the even share. */
	private double scheduleChiSquare(int size, int orders, int draws) {
		java.util.Map<List<Integer>, Integer> count = new java.util.HashMap<>();
		for (int i = 0; i < draws; i++)
			count.merge(random.nextSchedule(size), 1, Integer::sum);
		assertEquals(orders, count.size());
		double even = (double) draws / orders, chi = 0;
		for (int c : count.values())
			chi += (c - even) * (c - even) / even;
		return chi;
	}

	/** Each order of a schedule has the same probability (bounds: p = 0.001). */
	@Test
	void scheduleTakesEveryOrderEvenly() {
		random.initRandom(1234);
		assertTrue(scheduleChiSquare(3, 6, 60000) < 20.5);
		assertTrue(scheduleChiSquare(4, 24, 48000) < 49.7);
	}

	/** A schedule of one element has one order and draws nothing. */
	@Test
	void scheduleOfOneDrawsNothing() {
		random.initRandom(3);
		long at = random.state();
		assertEquals(List.of(0), random.nextSchedule(1));
		assertEquals(List.of(), random.nextSchedule(0));
		assertEquals(at, random.state());
	}

	@Test
	void stringLengthAndDefaultLength() {
		random.initRandom(9);
		assertEquals(6, random.nextString(6).length());
		for (int i = 0; i < 200; i++) {
			int n = random.nextString().length();
			assertTrue(n >= 1 && n <= 16);
		}
	}

	@Test
	void retryLimit() {
		random.limitRetry(2000);
		RuntimeException e = assertThrows(RuntimeException.class, () -> random.limitRetry(2001));
		assertEquals("randomize fail", e.getMessage());
		assertThrows(RuntimeException.class, () -> random.setRetryLimit(0));
	}

	@Test
	void nextStringDrawsFromAllLettersAndDigits() {
		random.initRandom(3);
		String s = random.nextString(20000);
		assertEquals(62, s.chars().distinct().count());
		assertTrue(s.chars().allMatch(c -> Character.isLetterOrDigit(c) && c < 128));
	}
}
