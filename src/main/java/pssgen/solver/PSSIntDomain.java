package pssgen.solver;

import java.math.BigInteger;
import java.util.*;
import java.util.List;

import pssgen.util.PSSRandom;
import pssgen.value.PSSBoolVal;
import pssgen.value.PSSIntVal;
import pssgen.value.PSSRangeVal;
import pssgen.value.PSSVal;

/**
 * This class provides a domain of integers: the values of its elements. A domain may
 * also name selected bits of its values and the values these bits take (see withSelect);
 * random() then draws a value of the elements with such bits. The elements alone decide
 * what is in the domain, so the constraint on the selected bits is still to be checked.
 */
public class PSSIntDomain extends PSSDomain {

	/** The draws that random() makes to find a value of the elements with the selected bits as given. */
	private static final int PLACE_TRIES = 16;

	/* domain elements, may be a PSSRangeVal or a PSSIntVal */
	List<PSSVal> m_list;

	/** The selected bits; a domain derived from this one by another method than join(PSSDomain) has none. */
	private List<Select> m_selects = Collections.emptyList();

	/** True when random() draws every value of the elements with the same probability (see evenly). */
	private boolean m_even;

	/**
	 * The bits [msb:lsb] of the values of a domain, in their two's complement form of
	 * width bits (PSS 3.1 Section 8.6.1), and the values these bits take, read as an
	 * unsigned number.
	 */
	private static final class Select {
		final int width;
		final boolean sign;
		final int msb;
		final int lsb;
		final PSSIntDomain values;

		Select(int width, boolean sign, int msb, int lsb, PSSIntDomain values) {
			this.width = width;
			this.sign = sign;
			this.msb = msb;
			this.lsb = lsb;
			this.values = values;
		}

		boolean sameBits(Select o) {
			return width == o.width && sign == o.sign && msb == o.msb && lsb == o.lsb;
		}

		private BigInteger mask() {
			return BigInteger.ONE.shiftLeft(msb - lsb + 1).subtract(BigInteger.ONE);
		}

		/** v with the selected bits replaced by bits, as a value of width bits. */
		BigInteger put(BigInteger v, BigInteger bits) {
			BigInteger u = v.and(BigInteger.ONE.shiftLeft(width).subtract(BigInteger.ONE));
			u = u.andNot(mask().shiftLeft(lsb)).or(bits.and(mask()).shiftLeft(lsb));
			return sign && u.testBit(width - 1) ? u.subtract(BigInteger.ONE.shiftLeft(width)) : u;
		}

		String text() {
			return "[" + (msb == lsb ? "" + msb : msb + ":" + lsb) + "] in " + values.getText();
		}
	}

	/**
	 * Constructs an empty domain.
	 */
	public PSSIntDomain() {
		m_list = new ArrayList<PSSVal>();
	}

	/**
	 * Constructs a domain with all integers of a specified width and signedness.
	 *
	 * @param width a bit size
	 * @param sign  a signedness
	 */
	public PSSIntDomain(int width, boolean sign) {
		m_list = new ArrayList<PSSVal>();
		PSSVal range_val = PSSRangeVal.getIntRangeVal(width, sign);
		m_list.add(range_val);
	}

	/**
	 * Constructs a domain with a single element.
	 *
	 * @param val a value
	 */
	public PSSIntDomain(PSSVal val) {
		m_list = new ArrayList<PSSVal>();
		m_list.add(val);
	}

	@Override
	public boolean isEmpty() {
		return m_list.size() == 0;
	}

	/**
	 * Inserts a value to this domain.
	 *
	 * @param item a value to be inserted
	 */
	public void addVal(PSSVal item) {
		m_list.add(item);
	}

	/**
	 * Returns the domain elements.
	 *
	 * @return the domain elements
	 */
	public List<PSSVal> getValList() {
		return m_list;
	}

	/**
	 * Returns the minimal element in this domain.
	 *
	 * @return the minimal element in this domain, or {@code null} if this domain is
	 *         empty
	 */
	public PSSVal getMin() {
		PSSVal min = null;
		for (int i = 0; i < m_list.size(); i++) {
			PSSVal item = m_list.get(i);
			if (min == null) {
				if (item.isRangeVal()) {
					min = item.getMin();
				} else {
					min = item;
				}
			} else {
				if (item.LessThan(min).toBool()) {
					min = item;
				}
			}
		}
		return min;
	}

	/**
	 * Returns the maximal element in this domain.
	 *
	 * @return the maximal element in this domain, or {@code null} if this domain is
	 *         empty
	 */
	public PSSVal getMax() {
		PSSVal max = null;
		for (int i = 0; i < m_list.size(); i++) {
			PSSVal item = m_list.get(i);
			if (max == null) {
				if (item.isRangeVal()) {
					max = item.getMax();
				} else {
					max = item;
				}
			} else {
				if (item.GreaterThan(max).toBool()) {
					max = item;
				}
			}
		}
		return max;
	}

	public PSSIntDomain join(List<PSSVal> list) {
		PSSIntDomain result = new PSSIntDomain();

		for (int i = 0; i < list.size(); i++) {
			PSSVal item = list.get(i);
			for (int j = 0; j < m_list.size(); j++) {
				PSSVal item2 = m_list.get(j);
				PSSVal join_val = item.join(item2);
				if (join_val != null) {
					result.addVal(join_val);
				}
			}
		}
		return result;
	}

	/**
	 * The values of both domains. Selected bits that both domains name take the values
	 * that both give them; the result is empty when no value is left for them.
	 */
	@Override
	public PSSIntDomain join(PSSDomain dom) {
		PSSIntDomain other = (PSSIntDomain) dom;
		PSSIntDomain result = join(other.getValList());
		if (m_selects.isEmpty() && other.m_selects.isEmpty())
			return result;
		List<Select> selects = new ArrayList<Select>(m_selects);
		for (Select s : other.m_selects) {
			int at = -1;
			for (int i = 0; i < selects.size() && at < 0; i++) {
				if (selects.get(i).sameBits(s))
					at = i;
			}
			if (at < 0) {
				selects.add(s);
				continue;
			}
			PSSIntDomain values = selects.get(at).values.join(s.values);
			if (values.isEmpty())
				return new PSSIntDomain();
			selects.set(at, new Select(s.width, s.sign, s.msb, s.lsb, values));
		}
		result.m_selects = selects;
		return result;
	}

	/**
	 * This domain with the bits [msb:lsb] of its values selected to take one of values. A
	 * value is read in its two's complement form of width bits, and the selected bits as
	 * an unsigned number (PSS 3.1 Section 8.6.1).
	 *
	 * @param width  the bit size of the values of this domain
	 * @param sign   true when the values of this domain are signed
	 * @param msb    the most significant selected bit, below width
	 * @param lsb    the least significant selected bit, from 0 to msb
	 * @param values the values of the selected bits; not empty
	 * @return a domain of the same elements with the selected bits
	 */
	public PSSIntDomain withSelect(int width, boolean sign, int msb, int lsb, PSSIntDomain values) {
		PSSIntDomain result = new PSSIntDomain();
		result.m_list.addAll(m_list);
		result.m_selects = new ArrayList<Select>(m_selects);
		result.m_selects.add(new Select(width, sign, msb, lsb, values));
		return result;
	}

	/**
	 * This domain with the selected bits of other added to its own.
	 *
	 * @param other a domain of the same variable
	 * @return a domain of the elements of this one with the selected bits of both
	 */
	public PSSIntDomain withSelectsOf(PSSIntDomain other) {
		if (other.m_selects.isEmpty())
			return this;
		PSSIntDomain result = new PSSIntDomain();
		result.m_list.addAll(m_list);
		result.m_selects = new ArrayList<Select>(m_selects);
		result.m_selects.addAll(other.m_selects);
		return result;
	}

	/** True when this domain names selected bits. */
	public boolean hasSelects() {
		return !m_selects.isEmpty();
	}

	/** True when this domain and other name the same selected bits, with the same values. */
	public boolean sameSelects(PSSIntDomain other) {
		if (m_selects.size() != other.m_selects.size())
			return false;
		for (int i = 0; i < m_selects.size(); i++) {
			if (!m_selects.get(i).text().equals(other.m_selects.get(i).text()))
				return false;
		}
		return true;
	}

	/**
	 * The bits of the values of this domain, values of a signed type of width bits, read
	 * as unsigned numbers (PSS 3.1 Section 8.7.1): a negative value v gives v + 2^width,
	 * any other value itself. Selected bits are not kept.
	 *
	 * @param width the bit size of the signed type
	 * @return a domain of values from 0 to 2^width - 1
	 */
	public PSSIntDomain bitsOf(int width) {
		BigInteger half = BigInteger.ONE.shiftLeft(width - 1);
		return moved(half.negate(), BigInteger.ZERO, half.subtract(BigInteger.ONE), BigInteger.ONE.shiftLeft(width),
				BigInteger.ZERO);
	}

	/**
	 * The values of a signed type of width bits whose bits, read as an unsigned number,
	 * are values of this domain: the inverse of bitsOf. A value from 2^(width-1) to
	 * 2^width - 1 gives itself minus 2^width, a value from 0 below 2^(width-1) itself;
	 * any other value gives none. Selected bits are not kept.
	 *
	 * @param width the bit size of the signed type
	 * @return a domain of values of that type
	 */
	public PSSIntDomain signedOf(int width) {
		BigInteger full = BigInteger.ONE.shiftLeft(width);
		return moved(BigInteger.ZERO, full.shiftRight(1), full.subtract(BigInteger.ONE), BigInteger.ZERO,
				full.negate());
	}

	/**
	 * The values of this domain from min to max, each one below cut moved by below and each
	 * other one moved by above.
	 */
	private PSSIntDomain moved(BigInteger min, BigInteger cut, BigInteger max, BigInteger below, BigInteger above) {
		PSSIntDomain result = new PSSIntDomain();
		for (BigInteger[] r : ranges(m_list)) {
			addMoved(result, r[0].max(min), r[1].min(cut.subtract(BigInteger.ONE)), below);
			addMoved(result, r[0].max(cut), r[1].min(max), above);
		}
		return result;
	}

	/** Adds the values from lo to hi, each moved by by, to d; none when lo is above hi. */
	private static void addMoved(PSSIntDomain d, BigInteger lo, BigInteger hi, BigInteger by) {
		if (lo.compareTo(hi) > 0)
			return;
		BigInteger l = lo.add(by);
		BigInteger h = hi.add(by);
		d.addVal(l.equals(h) ? new PSSIntVal(l) : new PSSRangeVal(l, h));
	}

	/** A domain of the elements of this one, without selected bits. */
	PSSIntDomain elements() {
		if (m_selects.isEmpty())
			return this;
		PSSIntDomain result = new PSSIntDomain();
		result.m_list.addAll(m_list);
		return result;
	}

	/**
	 * This domain, drawn from by value whatever the number of its elements: random() of a
	 * domain of one element otherwise draws its index first and then a value of it (see
	 * randomElement). For a domain that a solver has cut into pieces that no constraint
	 * names, as PSSPropagator does for 'unique'.
	 */
	PSSIntDomain evenly() {
		PSSIntDomain result = new PSSIntDomain();
		result.m_list = m_list;
		result.m_selects = m_selects;
		result.m_even = true;
		return result;
	}

	/** The values of items as {min, max} ranges in ascending order that neither meet nor touch. */
	static List<BigInteger[]> ranges(List<PSSVal> items) {
		List<BigInteger[]> all = new ArrayList<BigInteger[]>();
		for (PSSVal item : items) {
			all.add(new BigInteger[] { item.isRangeVal() ? item.getMin().toBigInteger() : item.toBigInteger(),
				item.isRangeVal() ? item.getMax().toBigInteger() : item.toBigInteger() });
		}
		all.sort((p, q) -> p[0].compareTo(q[0]));
		List<BigInteger[]> res = new ArrayList<BigInteger[]>();
		for (BigInteger[] r : all) {
			BigInteger[] last = res.isEmpty() ? null : res.get(res.size() - 1);
			if (last != null && r[0].compareTo(last[1].add(BigInteger.ONE)) <= 0)
				last[1] = last[1].max(r[1]);
			else
				res.add(r);
		}
		return res;
	}

	@Override
	public PSSIntDomain union(PSSDomain dom) {
		List<PSSVal> list = ((PSSIntDomain) dom).getValList();
		return union(list);
	}

	public PSSIntDomain union(List<PSSVal> list) {
		PSSIntDomain result = new PSSIntDomain();

		for (int i = 0; i < list.size(); i++) {
			PSSVal item = list.get(i);
			result.addVal(item);
		}
		for (int j = 0; j < m_list.size(); j++) {
			PSSVal item2 = m_list.get(j);
			result.addVal(item2);
		}
		return result;
	}

	@Override
	public PSSIntDomain reduceDomainEqual(PSSVal val) {
		if (InRange(val).toBool()) {
			return new PSSIntDomain(val);
		} else {
			return new PSSIntDomain();
		}
	}

	@Override
	public PSSIntDomain reduceDomainLessEqual(PSSVal val) {
		PSSIntDomain result = new PSSIntDomain();

		for (int i = 0; i < m_list.size(); i++) {
			PSSVal item = m_list.get(i);
			PSSVal tmp_item = item.reduceLessEqual(val);
			if (tmp_item != null) {
				result.addVal(tmp_item);
			}
		}
		return result;
	}

	@Override
	public PSSIntDomain reduceDomainLessThan(PSSVal val) {
		/* TODO: will this subtraction underflow? */
		PSSVal tmp_val = val.Sub(PSSIntVal.ONE());
		return reduceDomainLessEqual(tmp_val);
	}

	@Override
	public PSSIntDomain reduceDomainGreaterThan(PSSVal val) {
		/* TODO: will this addition overflow? */
		PSSVal tmp_val = val.Add(PSSIntVal.ONE());
		return reduceDomainGreaterEqual(tmp_val);
	}

	@Override
	public PSSIntDomain reduceDomainGreaterEqual(PSSVal val) {
		PSSIntDomain result = new PSSIntDomain();

		for (int i = 0; i < m_list.size(); i++) {
			PSSVal item = m_list.get(i);
			PSSVal tmp_item = item.reduceGreaterEqual(val);
			if (tmp_item != null) {
				result.addVal(tmp_item);
			}
		}
		return result;
	}

	@Override
	public PSSIntDomain reduceDomainNotEqual(PSSVal val) {
		PSSIntDomain result = new PSSIntDomain();

		for (int i = 0; i < m_list.size(); i++) {
			PSSVal item = m_list.get(i);
			if (item.isRangeVal()) {
				PSSVal min = item.getMin();
				PSSVal max = item.getMax();
				if (min.Equal(val).toBool()) {
					min = min.Add(PSSIntVal.ONE());
					result.addVal(new PSSRangeVal(min.toBigInteger(), max.toBigInteger()));
				} else if (max.Equal(val).toBool()) {
					max = max.Sub(PSSIntVal.ONE());
					result.addVal(new PSSRangeVal(min.toBigInteger(), max.toBigInteger()));
				} else if (item.InRange(val).toBool()) {
					PSSVal tmp1 = val.Sub(PSSIntVal.ONE());
					PSSVal tmp2 = val.Add(PSSIntVal.ONE());
					result.addVal(new PSSRangeVal(min.toBigInteger(), tmp1.toBigInteger()));
					result.addVal(new PSSRangeVal(tmp2.toBigInteger(), max.toBigInteger()));
				} else {
					result.addVal(item);
				}
			} else {
				if (item.NotEqual(val).toBool()) {
					result.addVal(item);
				}
			}
		}
		return result;
	}

	@Override
	public PSSIntDomain reduceDomainIn(List<PSSVal> list) {
		return join(list);
	}

	/**
	 * A value of this domain. With selected bits it is a value of the elements whose
	 * selected bits are replaced by values drawn for them, when one of PLACE_TRIES such
	 * values is a value of the elements; a value of the elements as drawn otherwise.
	 */
	@Override
	public PSSVal random(PSSRandom random) {
		if (isEmpty())
			return null;
		if (m_selects.isEmpty())
			return randomElement(random);

		for (int i = 0; i < PLACE_TRIES; i++) {
			BigInteger v = randomElement(random).toBigInteger();
			for (Select s : m_selects)
				v = s.put(v, s.values.random(random).toBigInteger());
			PSSVal placed = new PSSIntVal(v);
			if (InRange(placed).toBool())
				return placed;
		}
		return randomElement(random);
	}

	/**
	 * A value of the elements, each with the same probability. A domain of several elements
	 * is drawn by value (randomValue), so that an element holding more values is taken more
	 * often. A domain of one element draws its index and then a value of it, the sequence
	 * of draws that the values of a seed for a field of one range rest on.
	 */
	private PSSVal randomElement(PSSRandom random) {
		if (m_even || m_list.size() > 1)
			return randomValue(random);
		int size = m_list.size();
		int randi = random.nextInt(0, size - 1);

		PSSVal item = m_list.get(randi);

		if (item.isRangeVal()) {
			return item.randomIn(random);
		} else {
			return item;
		}
	}

	/** The number of values of the elements, a value in two elements counted once. */
	BigInteger count() {
		BigInteger count = BigInteger.ZERO;
		for (BigInteger[] r : ranges(m_list))
			count = count.add(r[1].subtract(r[0])).add(BigInteger.ONE);
		return count;
	}

	/** A value of the elements, each with the same probability. */
	private PSSVal randomValue(PSSRandom random) {
		List<BigInteger[]> ranges = ranges(m_list);
		BigInteger k = random.nextBigInteger(BigInteger.ZERO, count().subtract(BigInteger.ONE));
		for (BigInteger[] r : ranges) {
			BigInteger size = r[1].subtract(r[0]).add(BigInteger.ONE);
			if (k.compareTo(size) < 0)
				return new PSSIntVal(r[0].add(k));
			k = k.subtract(size);
		}
		throw new IllegalStateException("a draw outside the values of a domain");
	}

	@Override
	public PSSBoolVal InRange(PSSVal lhs) {
		for (int i = 0; i < m_list.size(); i++) {
			PSSVal item = m_list.get(i);
			if (item.InRange(lhs).toBool()) {
				return PSSBoolVal.TRUE;
			}
		}
		return PSSBoolVal.FALSE;
	}

	@Override
	public String getText() {
		String text = "";

		for (int i = 0; i < m_list.size(); i++) {
			PSSVal item = m_list.get(i);

			if (text.length() == 0) {
				text = text.concat(item.getText());
			} else {
				text = text.concat(", " + item.getText());
			}
		}
		text = "{" + text + "}";
		for (Select s : m_selects)
			text += " " + s.text();
		return text;
	}

}
