package pssgen.model;

import java.math.BigInteger;
import java.util.*;

import pssgen.inst.PSSInst;
import pssgen.inst.PSSIntInst;
import pssgen.util.PSSMessage;

public class PSSIntModel extends PSSModel {

	/** the bit size of data type {@code int} without a width (PSS 3.1 Section 7.2, Table 6) */
	public static final int INT_SIZE = 32;

	/**
	 * the least bit size of an unsized number: 4.6.1 asks for at least 32, and PSSGen gives
	 * 65 so that a 64-bit unsigned value is positive; also the width of a field of an enum
	 * type with an item outside the 32-bit signed range
	 */
	public static final int UNSIZED_NUMBER_SIZE = 65;

	/** the default bit size for data type {@code bit} */
	public static final int DEFAULT_BIT_SIZE = 1;

	/** the default signedness for unsized unbased decimal numbers */
	public static final boolean DEFAULT_DECIMAL_SIGNEDNESS = true;

	/** the default signedness for unsized unbased octal numbers */
	public static final boolean DEFAULT_OCTAL_SIGNEDNESS = true;

	/** the default signedness for unsized unbased decimal numbers */
	public static final boolean DEFAULT_HEXADECIMAL_SIGNEDNESS = false;

	/** the bit size; read through getSize(), which first evaluates a pending width */
	private int m_width;

	/**
	 * the evaluation of a width that names a constant, until it has run; null for a width
	 * known when the type is built
	 */
	private transient Width m_pending;

	/** true while m_pending runs */
	private transient boolean m_resolving;

	/** the signedness */
	boolean m_sign;

	/** the value an instance of this type starts with; null for 0 */
	private BigInteger m_initial;

	/** the default type model for unsized unbased decimal numbers; never modified */
	private static final PSSIntModel DEFAULT_DEC_MODEL = new PSSIntModel(UNSIZED_NUMBER_SIZE, true);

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
		m_written = false;
	}

	/**
	 * The evaluation of a width that is a constant expression naming a constant (PSS 3.1
	 * Section 7.2.1 c)). The names resolve only once every declaration of the model is
	 * known, so the type is built before its width has a value.
	 */
	public interface Width {
		/**
		 * Evaluates the width of type and gives type what depends on it (setInitial).
		 *
		 * @param type the type whose width this is
		 * @return the width, a positive number
		 */
		int value(PSSIntModel type);
	}

	/**
	 * An integer type whose width is the value of a constant expression that names a
	 * constant; width evaluates it when the width is first read (getSize).
	 *
	 * @param text  the type as written, e.g. "int[cfg.xlen+1]"
	 * @param sign  the signedness
	 * @param width the evaluation of the width
	 */
	public PSSIntModel(String text, boolean sign, Width width) {
		super(text);
		m_sign = sign;
		m_initial = null;
		m_pending = width;
		m_written = true;
	}

	/** true for a type built with a Width: its text stays the type as written */
	private final transient boolean m_written;

	/**
	 * True while the width names a constant and has not been evaluated: the model is
	 * being built, and the width has no value yet.
	 */
	public boolean isPending() {
		return m_pending != null;
	}

	/**
	 * Evaluates a pending width (see Width). A width whose evaluation reads the width
	 * itself, through a constant of this type, has no value.
	 */
	public void resolveWidth() {
		if (m_pending == null)
			return;
		if (m_resolving)
			PSSMessage.Error("PSS 3.1 Section 7.2.1", "A width cannot depend on itself");
		m_resolving = true;
		try {
			m_width = m_pending.value(this);
		} finally {
			m_resolving = false;
		}
		m_pending = null;
	}

	/**
	 * Sets the value an instance of this type starts with, for a type whose width is
	 * evaluated after the type is built (see Width).
	 *
	 * @param initial the default value, a value of the type; null for 0
	 */
	public void setInitial(BigInteger initial) {
		m_initial = initial;
	}

	@Override
	public PSSInst declInst(String id, boolean rand) {
		int width = getSize();
		if (m_initial != null)
			return new PSSIntInst(id, rand, width, m_sign, m_initial);
		PSSIntInst var = new PSSIntInst(id, rand, width, m_sign);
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
		resolveWidth();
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

	/**
	 * The type as text. A width that names a constant is given as written, e.g.
	 * "bit[cfg.xlen+1]", before and after it is evaluated: a name built while the source
	 * is read, as that of an array type, would otherwise evaluate the width before the
	 * constants declared later are known, and the text of an expression that holds the
	 * type, a key of a map literal by its hash, would change once the width is known.
	 */
	@Override
	public String getText() {
		if (m_written)
			return getId();
		if (m_sign) {
			if (m_width == INT_SIZE) {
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
			return m_sign == m.m_sign && getSize() == m.getSize();
		}
		return false;
	}

}
