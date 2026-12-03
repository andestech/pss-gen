package pssgen.value;

import java.math.*;

import pssgen.model.PSSIntModel;
import pssgen.model.PSSModel;
import pssgen.util.PSSMessage;

public class PSSIntVal extends PSSVal {

	BigInteger m_val;

	public PSSIntVal(int val) {
		this(BigInteger.valueOf(val), PSSIntModel.getDefaultDecimalModel());
	}
	public PSSIntVal(int val, int width, boolean sign) {
		this(BigInteger.valueOf(val), new PSSIntModel(width, sign));
	}
	public PSSIntVal(int val, PSSModel model) {
		this(BigInteger.valueOf(val), model);
	}
	public PSSIntVal(BigInteger val) {
		this(val, PSSIntModel.getDefaultDecimalModel());
	}
	public PSSIntVal(BigInteger val, int width, boolean sign) {
		this(val, new PSSIntModel(width, sign));
	}
	public PSSIntVal(BigInteger val, PSSModel model) {
		super(model);
		m_val = val;
		PSSIntModel int_model = (PSSIntModel)model;
		int width = int_model.getSize();
		// a value that fits the width is kept as it is, so a wide type builds no mask
		if (!int_model.isSigned() && width != PSSIntModel.UNSIZED_NUMBER_SIZE
				&& (m_val.signum() < 0 || m_val.bitLength() > width)) {
			m_val = _extract(width - 1, 0);
		}
	}

	public static PSSIntVal ONE() {
		return new PSSIntVal(BigInteger.ONE);
	}

	/**
	 * PSS 3.1 Section 7.12.1 d): makes this the value cast to the integer type type. The
	 * value is truncated or extended to the bit size of the type (Section 8.7.2: a signed
	 * value is sign-extended, an unsigned one zero-extended, which both keep the number)
	 * and read as a value of the type: the low bits of the number, as two's complement
	 * when the type is signed. So a number that the type holds is kept.
	 */
	@Override
	public void setTypeModel (PSSModel type) {
		if (!(type instanceof PSSIntModel)) {
			PSSMessage.Fatal("Casting integer to " + type.getClass().getSimpleName() + " is not yet support");
		}
		PSSIntModel to = (PSSIntModel) type;
		int width = to.getSize();
		m_val = _extract(width - 1, 0);
		if (to.isSigned() && width > 0 && m_val.testBit(width - 1))
			m_val = m_val.subtract(BigInteger.ONE.shiftLeft(width));
		super.setTypeModel(type);
	}

	@Override
	public String getText() {
		return m_val.toString(10);
	}

	@Override
	public String toTargetCode() {
		return m_val.toString(10);
	}

	@Override
	public PSSVal join(PSSVal val) {
		if (val.isRangeVal()) {
			BigInteger min = val.getMin().toBigInteger();
			BigInteger max = val.getMax().toBigInteger();
			if ((m_val.compareTo(min) >= 0) && (m_val.compareTo(max) <= 0)) {
				return new PSSIntVal(m_val);
			} else {
				return null;
			}
		} else {
			if (m_val.compareTo(val.toBigInteger()) == 0) {
				return new PSSIntVal(m_val);
			} else {
				return null;
			}
		}
	}

	@Override
	public BigInteger toBigInteger() {
		return m_val;
	}

	@Override
	public int toInt() {
		return m_val.intValue();
	}

	@Override
	public String toStr() {
		PSSMessage.Error("INTVAL", "BitVal cannot be converted to string");
		return "";
	}

	@Override
	public boolean toBool() {
		return m_val.compareTo(BigInteger.ZERO) != 0;
	}

	@Override
	public PSSVal extract (int msb, int lsb) {
		if (msb < lsb) PSSMessage.Fatal(getClass().getSimpleName() + "::extract(msb,lsb): msb should not small than lsb");
		if (msb < 0 || lsb < 0) PSSMessage.Fatal(getClass().getSimpleName() + "::extract(msb,lsb): msb/lsb should be non-neg value");
		return new PSSIntVal(_extract(msb, lsb), msb-lsb+1, false);
	}
	protected BigInteger _extract (int msb, int lsb) {
		BigInteger mask = BigInteger.ONE.shiftLeft(msb - lsb + 1);
		mask = mask.subtract(BigInteger.ONE);
		BigInteger ret = m_val.shiftRight(lsb);
		ret = ret.and(mask);
		return ret;
	}

	@Override
	public PSSBoolVal Equal (PSSVal rhs) {
		BigInteger rhs_int = rhs.toBigInteger();
		return Equal(rhs_int);
	}
	@Override
	public PSSBoolVal Equal (int rhs) {
		BigInteger rhs_int = BigInteger.valueOf(rhs);
		return Equal(rhs_int);
	}
	protected PSSBoolVal Equal (BigInteger rhs) {
		boolean result = m_val.equals(rhs);
		return PSSBoolVal.valueOf(result);
	}

	@Override
	public PSSBoolVal NotEqual (PSSVal rhs) {
		BigInteger rhs_int = rhs.toBigInteger();
		return NotEqual(rhs_int);
	}
	@Override
	public PSSBoolVal NotEqual (int rhs) {
		BigInteger rhs_int = BigInteger.valueOf(rhs);
		return NotEqual(rhs_int);
	}
	protected PSSBoolVal NotEqual (BigInteger rhs) {
		boolean result = m_val.equals(rhs);
		return PSSBoolVal.valueOf(!result);
	}


	@Override
	public PSSBoolVal GreaterThan (PSSVal rhs) {
		BigInteger rhs_int = rhs.toBigInteger();
		return GreaterThan(rhs_int);
	}
	@Override
	public PSSBoolVal GreaterThan (int rhs) {
		BigInteger rhs_int = BigInteger.valueOf(rhs);
		return GreaterThan(rhs_int);
	}
	protected PSSBoolVal GreaterThan (BigInteger rhs) {
		boolean result = m_val.compareTo(rhs) == 1;
		return PSSBoolVal.valueOf(result);
	}

	@Override
	public PSSBoolVal GreaterEqual (PSSVal rhs) {
		BigInteger rhs_int = rhs.toBigInteger();
		return GreaterEqual(rhs_int);
	}
	@Override
	public PSSBoolVal GreaterEqual (int rhs) {
		BigInteger rhs_int = BigInteger.valueOf(rhs);
		return GreaterEqual(rhs_int);
	}
	protected PSSBoolVal GreaterEqual (BigInteger rhs) {
		boolean result = m_val.compareTo(rhs) >= 0;
		return PSSBoolVal.valueOf(result);
	}

	@Override
	public PSSBoolVal LessEqual (PSSVal rhs) {
		BigInteger rhs_int = rhs.toBigInteger();
		return LessEqual(rhs_int);
	}
	@Override
	public PSSBoolVal LessEqual (int rhs) {
		BigInteger rhs_int = BigInteger.valueOf(rhs);
		return LessEqual(rhs_int);
	}
	protected PSSBoolVal LessEqual (BigInteger rhs) {
		boolean result = m_val.compareTo(rhs) <= 0;
		return PSSBoolVal.valueOf(result);
	}

	@Override
	public PSSBoolVal LessThan (PSSVal rhs) {
		BigInteger rhs_int = rhs.toBigInteger();
		return LessThan(rhs_int);
	}
	@Override
	public PSSBoolVal LessThan (int rhs) {
		BigInteger rhs_int = BigInteger.valueOf(rhs);
		return LessThan(rhs_int);
	}
	protected PSSBoolVal LessThan (BigInteger rhs) {
		boolean result = m_val.compareTo(rhs) < 0;
		return PSSBoolVal.valueOf(result);
	}

	@Override
	public PSSVal Add (PSSVal rhs) {
		BigInteger rhs_int = rhs.toBigInteger();
		return Add(rhs_int);
	}
	@Override
	public PSSVal Add (int rhs) {
		BigInteger rhs_int = BigInteger.valueOf(rhs);
		return Add(rhs_int);
	}
	protected PSSVal Add (BigInteger rhs) {
		BigInteger result = m_val.add(rhs);
		return new PSSIntVal(result);
	}

	@Override
	public PSSVal Sub (PSSVal rhs) {
		BigInteger rhs_int = rhs.toBigInteger();
		return Sub(rhs_int);
	}
	@Override
	public PSSVal Sub (int rhs) {
		BigInteger rhs_int = BigInteger.valueOf(rhs);
		return Sub(rhs_int);
	}
	protected PSSVal Sub (BigInteger rhs) {
		BigInteger result = m_val.subtract(rhs);
		return new PSSIntVal(result);
	}

	@Override
	public PSSVal Mul (PSSVal rhs) {
		BigInteger rhs_int = rhs.toBigInteger();
		return Mul(rhs_int);
	}
	@Override
	public PSSVal Mul (int rhs) {
		BigInteger rhs_int = BigInteger.valueOf(rhs);
		return Mul(rhs_int);
	}
	protected PSSVal Mul (BigInteger rhs) {
		BigInteger result = m_val.multiply(rhs);
		return new PSSIntVal(result);
	}

	@Override
	public PSSVal Div (PSSVal rhs) {
		BigInteger rhs_int = rhs.toBigInteger();
		return Div(rhs_int);
	}
	@Override
	public PSSVal Div (int rhs) {
		BigInteger rhs_int = BigInteger.valueOf(rhs);
		return Div(rhs_int);
	}
	protected PSSVal Div (BigInteger rhs) {
		// PSS 3.1 Section 8.5.1: "Division or modulus by zero shall be considered illegal."
		if (rhs.signum() == 0)
			PSSMessage.Error("PSS 3.1 Section 8.5.1", "division by zero: " + getText() + " / 0");
		BigInteger result = m_val.divide(rhs);
		return new PSSIntVal(result);
	}

	@Override
	public PSSVal Mod (PSSVal rhs) {
		BigInteger rhs_int = rhs.toBigInteger();
		return Mod(rhs_int);
	}
	@Override
	public PSSVal Mod (int rhs) {
		BigInteger rhs_int = BigInteger.valueOf(rhs);
		return Mod(rhs_int);
	}
	protected PSSVal Mod (BigInteger rhs) {
		// PSS 3.1 Section 8.5.1: "Division or modulus by zero shall be considered illegal."
		if (rhs.signum() == 0)
			PSSMessage.Error("PSS 3.1 Section 8.5.1", "modulus by zero: " + getText() + " % 0");
		// PSS 3.1 Section 8.5.1: the result of a modulus operation takes the sign of the first operand.
		BigInteger result = m_val.remainder(rhs);
		return new PSSIntVal(result);
	}

	@Override
	public PSSVal LeftShift (PSSVal rhs) {
		return shiftLeft(m_val, rhs);
	}
	/**
	 * v << rhs on integers of unlimited size (PSS 3.1 Section 8.5.7). The amount is not
	 * narrowed to a Java int: a value of 0 stays 0 by any amount, and the result of
	 * another value shifted by more than a Java int holds cannot be held.
	 */
	static PSSVal shiftLeft(BigInteger v, PSSVal rhs) {
		BigInteger n = amount(rhs);
		if (n.signum() < 0) PSSMessage.Error("PSS 3.1 Section 8.5.7 Shift operators", "shift operand should not be negative value: " + n);
		if (n.bitLength() <= 31)
			return new PSSIntVal(v.shiftLeft(n.intValue()));
		if (v.signum() != 0) PSSMessage.Error("PSS 3.1 Section 8.5.7 Shift operators", "the result of a left shift by " + n + " bit positions is too large to be held");
		return new PSSIntVal(BigInteger.ZERO);
	}
	/** The amount of a shift; a value that is no integer value is the error of toInt. */
	private static BigInteger amount(PSSVal rhs) {
		return rhs instanceof PSSIntVal ? rhs.toBigInteger() : BigInteger.valueOf(rhs.toInt());
	}
	/**
	 * v >> rhs on integers of unlimited size (PSS 3.1 Section 8.5.7). The amount is not
	 * narrowed to a Java int: more bit positions than a Java int holds leave no bit of
	 * the value, 0, or -1 for a negative value, whose sign is kept.
	 */
	static BigInteger shiftRight(BigInteger v, PSSVal rhs) {
		BigInteger n = amount(rhs);
		if (n.signum() < 0) PSSMessage.Error("PSS 3.1 Section 8.5.7 Shift operators", "shift operand should not be negative value: " + n);
		if (n.bitLength() <= 31)
			return v.shiftRight(n.intValue());
		return v.signum() < 0 ? BigInteger.ONE.negate() : BigInteger.ZERO;
	}
	/**
	 * PSS 3.1 Section 8.7.1, Table 22: the shifted operand is context-determined, so
	 * the result keeps the bits shifted past this value's own width, as the result of
	 * every other operator does; an assignment then truncates it to the target width
	 * (Section 8.7.2).
	 */
	@Override
	public PSSVal LeftShift (int rhs) {
		if (rhs < 0) PSSMessage.Error("PSS 3.1 Section 8.5.7 Shift operators", "shift operand should not be negative value: " + rhs);

		BigInteger result = m_val.shiftLeft(rhs);
		return new PSSIntVal(result);
	}

	@Override
	public PSSVal RightShift (PSSVal rhs) {
		return new PSSIntVal(shiftRight(m_val, rhs), (PSSIntModel)super.getTypeModel());
	}
	@Override
	public PSSVal RightShift (int rhs) {
		if (rhs < 0) PSSMessage.Error("PSS 3.1 Section 8.5.7 Shift operators", "shift operand should not be negative value: " + rhs);

		PSSIntModel model = (PSSIntModel)super.getTypeModel();
		BigInteger result = m_val.shiftRight(rhs);
		return new PSSIntVal(result, model);
	}

	@Override
	public PSSBoolVal InRange(PSSVal lhs) {
		return Equal(lhs);
	}

	@Override
	public PSSVal BitwiseAnd (PSSVal rhs) {
		BigInteger rhs_int = rhs.toBigInteger();
		return BitwiseAnd(rhs_int);
	}
	@Override
	public PSSVal BitwiseAnd (int rhs) {
		BigInteger rhs_int = BigInteger.valueOf(rhs);
		return BitwiseAnd(rhs_int);
	}
	public PSSVal BitwiseAnd (BigInteger rhs) {
		BigInteger result = m_val.and(rhs);
		return new PSSIntVal(result);
	}

	@Override
	public PSSVal BitwiseOr (PSSVal rhs) {
		BigInteger rhs_int = rhs.toBigInteger();
		return BitwiseOr(rhs_int);
	}
	@Override
	public PSSVal BitwiseOr (int rhs) {
		BigInteger rhs_int = BigInteger.valueOf(rhs);
		return BitwiseOr(rhs_int);
	}
	public PSSVal BitwiseOr (BigInteger rhs) {
		BigInteger result = m_val.or(rhs);
		return new PSSIntVal(result);
	}

	@Override
	public PSSVal BitwiseXor (PSSVal rhs) {
		BigInteger rhs_int = rhs.toBigInteger();
		return BitwiseXor(rhs_int);
	}
	@Override
	public PSSVal BitwiseXor (int rhs) {
		BigInteger rhs_int = BigInteger.valueOf(rhs);
		return BitwiseXor(rhs_int);
	}
	protected PSSVal BitwiseXor (BigInteger rhs) {
		BigInteger result = m_val.xor(rhs);
		return new PSSIntVal(result);
	}

	@Override
	public PSSVal BitwiseNot() {
		BigInteger result = m_val.not();
		return new PSSIntVal(result);
	}

	@Override
	public PSSVal UnaryMinus() {
		BigInteger result = m_val.negate();
		return new PSSIntVal(result);
	}

	// Adjust Range
	@Override
	public PSSVal reduceLessEqual(PSSVal val) {
		BigInteger val_int = val.toBigInteger();
		if (m_val.compareTo(val_int) <= 0) {
			return new PSSIntVal(m_val);
		} else {
			return null;
		}
	}

	@Override
	public PSSVal reduceGreaterEqual(PSSVal val) {
		BigInteger val_int = val.toBigInteger();
		if (m_val.compareTo(val_int) >= 0) {
			return new PSSIntVal(m_val);
		} else {
			return null;
		}
	}

	@Override
	public int compareTo(PSSVal o) {
		if (o instanceof PSSIntVal) {
			PSSIntVal i = (PSSIntVal) o;
			return m_val.compareTo(i.m_val);
		}
		return super.compareTo(o);
	}

	@Override
	public boolean equals(Object o) {
		if (o instanceof PSSIntVal) {
			PSSIntVal i = (PSSIntVal) o;
			return m_val.equals(i.m_val);
		}
		return false;
	}

	/**
	 * With -warn_int_overflow, the value on integers of unlimited size of the expression
	 * that gave this value, when that differs from it (see withUnbounded); else null.
	 */
	public BigInteger unbounded() {
		return null;
	}

	/**
	 * This value, as a new value of the same type that also carries u, the value of the
	 * expression that gave it on integers of unlimited size: a store that narrows it to u
	 * keeps what the expression means and is not reported (see PSSIntInst.assign). The
	 * value goes wherever this one would, so u reaches the store however far it is.
	 *
	 * @param u the value on integers of unlimited size
	 * @return the value
	 */
	public PSSIntVal withUnbounded(BigInteger u) {
		return new Unbounded(m_val, getTypeModel(), u);
	}

	/** a value that carries the value of its expression on integers of unlimited size */
	private static final class Unbounded extends PSSIntVal {
		private final BigInteger m_unbounded;

		Unbounded(BigInteger val, PSSModel model, BigInteger u) {
			super(val, model);
			m_unbounded = u;
		}

		@Override
		public BigInteger unbounded() {
			return m_unbounded;
		}
	}

}
