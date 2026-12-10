package pssgen.util;

import java.util.*;
import java.math.*;

/** The random source of one run: the seed, its java.util.Random and the retry limit. */
public final class PSSRandom {
	private static final String m_alphabet = "abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789";

	private final PSSLog m_log;
	private int i_RetryLimit = 2000;	// Max. iteration of randomization
	private Source m_rand;
	private long m_seed;

	public PSSRandom(PSSLog log) {
		m_log = log;
	}

	public void setRetryLimit (int val) {
		if (val < 1) PSSMessage.Fatal("RetryLimit must greater than 0: value = " + String.valueOf(val));
		m_log.Info("Change retry limit: " + String.valueOf(i_RetryLimit) + " -> " + String.valueOf(val));
		i_RetryLimit = val;
	}

	public void initRandom(long seed) {
		m_log.Info("random seed is " + String.valueOf(seed));
		m_seed = seed;
		m_rand = new Source(seed);
	}
	public long getSeed() {
		return m_seed;
	}
	public Random getRandomObj() {
		return m_rand;
	}
	public String nextString(int len) {
		String str = "";
		for (int i=0; i<len; i++) {
			str = str + m_alphabet.charAt(m_rand.nextInt(m_alphabet.length()));
		}
		return str;
	}
	public String nextString() {
		int len = nextInt(1, 16);
		return nextString(len);
	}
	/**
	 * A random order of 0 .. size-1, each of the size! orders with the same probability:
	 * position i takes one of the indices not yet placed, drawn uniformly (Fisher-Yates).
	 *
	 * @param size the number of indices
	 * @return the indices in the order drawn
	 */
	public ArrayList<Integer> nextSchedule(int size) {
		ArrayList<Integer> schedule = new ArrayList<Integer>();

		for (int i=0; i<size; i++) {
			schedule.add(i);
		}

		for (int i=0; i+1<size; i++) {
			Collections.swap(schedule, i, nextInt(i, size-1));
		}
		return schedule;
	}
	/** The number of draws after which limitRetry ends a randomization. */
	public int retryLimit() {
		return i_RetryLimit;
	}
	public void limitRetry(int retry) {
		if (retry > i_RetryLimit) {
			PSSMessage.Fatal("randomize fail");
		}
	}
	public int nextInt() {
		return m_rand.nextInt();
	}
	public BigInteger nextBigInteger(int numBits, boolean sign) {
		BigInteger rand_val = new BigInteger(numBits, m_rand);	// range 0 to (2^numBits - 1)
		if (sign) {
			BigInteger bias = BigInteger.ONE.shiftLeft(numBits-1);
			rand_val = rand_val.subtract(bias);
		}
		return rand_val;
	}
	public BigInteger nextBigInteger(BigInteger min, BigInteger max) {
		if(max.compareTo(min) < 0) {
			BigInteger tmp = min;
			min = max;
			max = tmp;
		} else if (max.compareTo(min) == 0) {
			return min;
		}
		max = max.add(BigInteger.ONE);

		BigInteger range = max.subtract(min);
		int length = range.bitLength();

		BigInteger result = new BigInteger(length, m_rand);
		while(result.compareTo(range) >= 0) {
			result = new BigInteger(length, m_rand);
		}
		result = result.add(min);
		return result;
	}
	public int nextInt(int min, int max) {
		return m_rand.nextInt(max-min+1) + min;
	}

	/**
	 * The position in the sequence of draws, which restore returns to: the draws after a
	 * solve that is taken back are those that the run would make without it.
	 *
	 * @return the position
	 */
	public long state() {
		return m_rand.m_state;
	}

	/**
	 * Returns to a position that state gave; the draws from there repeat.
	 *
	 * @param state a position
	 */
	public void restore(long state) {
		m_rand.m_state = state;
	}

	/**
	 * java.util.Random, the same sequence for a seed, with a state that can be read and
	 * set again: every draw of Random goes through next().
	 */
	private static final class Source extends Random {
		private static final long serialVersionUID = 1L;
		private static final long MULTIPLIER = 0x5DEECE66DL;
		private static final long ADDEND = 0xBL;
		private static final long MASK = (1L << 48) - 1;
		/** set by the constructor of Random through setSeed */
		private long m_state;

		Source(long seed) {
			super(seed);
		}

		@Override
		public synchronized void setSeed(long seed) {
			m_state = (seed ^ MULTIPLIER) & MASK;
		}

		@Override
		protected int next(int bits) {
			m_state = (m_state * MULTIPLIER + ADDEND) & MASK;
			return (int) (m_state >>> (48 - bits));
		}
	}
}
