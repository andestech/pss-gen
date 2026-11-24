package pssgen.model;

import java.math.BigInteger;
import java.util.*;

import pssgen.inst.PSSInst;
import pssgen.inst.PSSIntInst;

public class PSSIntModel extends PSSModel {

	/** the default bit size for data type {@code int} */
	public static final int DEFAULT_INT_SIZE = 65;

	/** the default bit size for data type {@code bit} */
	public static final int DEFAULT_BIT_SIZE = 1;

	/** the default signedness for unsized unbased decimal numbers */
	public static final boolean DEFAULT_DECIMAL_SIGNEDNESS = true;

	/** the default signedness for unsized unbased octal numbers */
	public static final boolean DEFAULT_OCTAL_SIGNEDNESS = true;

	/** the default signedness for unsized unbased decimal numbers */
	public static final boolean DEFAULT_HEXADECIMAL_SIGNEDNESS = false;

	/** the bit size */
	int m_width;

	/** the signedness */
	boolean m_sign;

	/** the value an instance of this type starts with; null for 0 */
	private final BigInteger m_initial;

	/** the default type model for unsized unbased decimal numbers; never modified */
	private static final PSSIntModel DEFAULT_DEC_MODEL = new PSSIntModel(DEFAULT_INT_SIZE, true);

	public PSSIntModel(int width, boolean sign) {
		this(width, sign, null);
	}

	/**
	 * An integer type whose instances start with initial, the default value of a type
	 * whose domain does not include 0 by PSS 3.1 Section 7.2.1 d).
	 *
	 * @param width   the bit size
	 * @param sign    the signedness
	 * @param initial the default value, a value of the type; null for 0
	 */
	public PSSIntModel(int width, boolean sign, BigInteger initial) {
		super(sign ? "int[" + width + "]" : "bit[" + width + "]");
		m_width = width;
		m_sign = sign;
		m_initial = initial;
	}

	@Override
	public PSSInst declInst(String id, boolean rand) {
		if (m_initial != null)
			return new PSSIntInst(id, rand, m_width, m_sign, m_initial);
		PSSIntInst var = new PSSIntInst(id, rand, m_width, m_sign);
		return var;
	}

	/**
	 * The value an instance of this type starts with.
	 *
	 * @return the default value, or null for 0
	 */
	public BigInteger getInitial() {
		return m_initial;
	}

	/**
	 * Returns the bit size of this integer type.
	 *
	 * @return the bit size of this integer type
	 */
	public int getSize() {
		return m_width;
	}

	/**
	 * Returns the signedness of this integer type.
	 *
	 * @return the signedness of this integer type
	 */
	public boolean isSigned() {
		return m_sign;
	}

	@Override
	public String getText() {
		if (m_sign) {
			if (m_width == DEFAULT_INT_SIZE) {
				return "int";
			} else {
				return "int [" + m_width + "]";
			}
		} else {
			if (m_width == DEFAULT_BIT_SIZE) {
				return "bit";
			} else {
				return "bit [" + m_width + "]";
			}
		}
	}

	/**
	 * Returns the default model for unsized unbased decimal integers.
	 *
	 * @return the default model for decimal integers
	 */
	public static PSSIntModel getDefaultDecimalModel() {
		return DEFAULT_DEC_MODEL;
	}

	@Override
	public boolean isCompatible(PSSModel model) {
		return model instanceof PSSIntModel;
	}

	@Override
	public boolean equals(Object obj) {
		if (obj instanceof PSSIntModel) {
			PSSIntModel m = (PSSIntModel) obj;
			return m_sign == m.m_sign && m_width == m.m_width;
		}
		return false;
	}

}
