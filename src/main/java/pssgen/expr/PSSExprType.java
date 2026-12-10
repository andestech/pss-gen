package pssgen.expr;

import java.util.List;

import pssgen.model.PSSBoolModel;
import pssgen.model.PSSDataTypeModel;
import pssgen.model.PSSFloatTypeModel;
import pssgen.model.PSSIntModel;
import pssgen.model.PSSModel;
import pssgen.util.PSSException;

/**
 * The type of an expression under PSS 3.1 Section 8.7: an integer type of a bit size and
 * a signedness, the Boolean type, or NONE. NONE is the type of an operand of any other
 * type (enum, string, chandle, collection, struct, action, component, reference, a
 * floating-point type, an unknown kind), and of an integer expression whose type is not
 * taken from the declarations, among them: an instance that holds values as given (see
 * PSSDeclaredTypes.of), a part-select whose bounds are not built of literals, the
 * operators PSSLiterals.only lists and static constants (see
 * PSSDeclaredTypes.constantBound) or are no valid bit indices of the path, a path or call
 * evaluated in a null scope or in a scope that is a reference, a path or call whose
 * declared type is not found (a name or member that does not resolve, a slice that is
 * no part-select, a function without a return type, a built-in method that
 * PSSDeclaredTypes.builtin does not list, a type name that does not resolve), an
 * integer model of bit size 0. An expression of type NONE is not typed by Section 8.7.
 * The fields of an instance are final; the model of an integer type (see
 * {@link #model}) is one object shared by all its users, which must not change it.
 */
public final class PSSExprType {

	/**
	 * What kind of type an expression has. FLOAT is reserved: floating-point constants
	 * are rejected.
	 */
	public enum Kind {
		INT, FLOAT, BOOL, NONE
	}

	/** int: 32 bits signed */
	public static final PSSExprType INT32 = of(PSSIntModel.INT_SIZE, true);

	/** int[65]: an unsized signed number */
	public static final PSSExprType INT65 = of(PSSIntModel.UNSIZED_NUMBER_SIZE, true);

	/** bit[65]: an unsized unsigned number */
	public static final PSSExprType BIT65 = of(PSSIntModel.UNSIZED_NUMBER_SIZE, false);

	/** bit: the type of a bit-select (PSS 3.1 Section 8.6.1) and of a reduction */
	public static final PSSExprType BIT1 = of(1, false);

	/** the Boolean type */
	public static final PSSExprType BOOL = new PSSExprType(1, false, Kind.BOOL);

	/** no type of Section 8.7 */
	public static final PSSExprType NONE = new PSSExprType(1, false, Kind.NONE);

	private final int m_width;
	private final boolean m_signed;
	private final Kind m_kind;
	/** the model of a value of this type; null unless kind is INT */
	private final PSSIntModel m_model;
	/**
	 * the type of the assignment target this type takes its bit size from (see
	 * fromTarget); null when it has none. equals and hashCode ignore it.
	 */
	private final PSSExprType m_target;

	private PSSExprType(int width, boolean signed, Kind kind) {
		this(width, signed, kind, null);
	}

	private PSSExprType(int width, boolean signed, Kind kind, PSSExprType target) {
		m_width = width;
		m_signed = signed;
		m_kind = kind;
		m_model = kind == Kind.INT ? new PSSIntModel(width, signed) : null;
		m_target = target;
	}

	/** type with target as the type its bit size comes from; it shares the model of type */
	private PSSExprType(PSSExprType type, PSSExprType target) {
		m_width = type.m_width;
		m_signed = type.m_signed;
		m_kind = type.m_kind;
		m_model = type.m_model;
		m_target = target;
	}

	/**
	 * Returns the integer type of a bit size and signedness.
	 *
	 * @param width  the bit size, at least 1
	 * @param signed true for int[width], false for bit[width]
	 * @return the type
	 * @throws IllegalArgumentException when width is less than 1
	 */
	public static PSSExprType of(int width, boolean signed) {
		if (width < 1)
			throw new IllegalArgumentException("an integer type has at least 1 bit: " + width);
		return new PSSExprType(width, signed, Kind.INT);
	}

	/** The bit size of an integer type; 1 for the other kinds. */
	public int width() {
		return m_width;
	}

	/** True for a signed integer type. */
	public boolean isSigned() {
		return m_signed;
	}

	public Kind kind() {
		return m_kind;
	}

	public boolean isInt() {
		return m_kind == Kind.INT;
	}

	public boolean isBool() {
		return m_kind == Kind.BOOL;
	}

	/**
	 * The model of a value of this type: one object, shared by every value made at this
	 * type, which a user must not change.
	 *
	 * @return the model, or null when this is not an integer type
	 */
	public PSSIntModel model() {
		return m_model;
	}

	/**
	 * PSS 3.1 Section 8.7.1, Table 22, for the arithmetic and bitwise operators: the
	 * larger bit size of a and b, signed only when both are.
	 *
	 * @return the type, or NONE when a or b is not an integer type
	 */
	public static PSSExprType larger(PSSExprType a, PSSExprType b) {
		if (!a.isInt() || !b.isInt())
			return NONE;
		return of(Math.max(a.m_width, b.m_width), a.m_signed && b.m_signed);
	}

	/**
	 * The common type of the operands of 'in' over a range or value list: the largest bit
	 * size of the types, signed only when all are.
	 *
	 * @param types the type of the left operand and of each item and bound
	 * @return the type, or NONE when the list is empty or a type in it is not an integer type
	 */
	public static PSSExprType common(List<PSSExprType> types) {
		if (types.isEmpty())
			return NONE;
		int width = 0;
		boolean signed = true;
		for (PSSExprType t : types) {
			if (!t.isInt())
				return NONE;
			width = Math.max(width, t.m_width);
			signed &= t.m_signed;
		}
		return of(width, signed);
	}

	/**
	 * The type of a value of a model: an integer type for an int or bit model of at least
	 * one bit, BOOL for the Boolean model, NONE for every other model and for null. A
	 * named type is resolved first; a name that does not resolve, and a floating-point
	 * type, which is not resolved, give NONE.
	 *
	 * @param m a model, or null
	 * @return the type
	 */
	public static PSSExprType forModel(PSSModel m) {
		if (m instanceof PSSFloatTypeModel)
			return NONE;
		if (m instanceof PSSDataTypeModel) {
			try {
				m = ((PSSDataTypeModel) m).resolve();
			} catch (PSSException e) {
				return NONE;
			}
		}
		if (m instanceof PSSIntModel) {
			PSSIntModel i = (PSSIntModel) m;
			return i.getSize() < 1 ? NONE : of(i.getSize(), i.isSigned());
		}
		if (m instanceof PSSBoolModel)
			return BOOL;
		return NONE;
	}

	/**
	 * PSS 3.1 Section 8.7.2: the type at which an expression of this type is evaluated as
	 * the source of an assignment to target. A wider integer target gives its bit size; the
	 * signedness stays that of the source. Any other pair gives this type.
	 *
	 * @param target the type of the target
	 * @return the type of the source
	 */
	public PSSExprType assignTo(PSSExprType target) {
		if (!isInt() || !target.isInt() || target.m_width <= m_width)
			return this;
		return of(target.m_width, m_signed);
	}

	/**
	 * A type equal to this one that names target as the type its bit size comes from, so
	 * that a diagnostic of a node evaluated at it can say so. For the type assignTo(target)
	 * gives a source narrower than target.
	 *
	 * @param target the type of the target
	 * @return the type
	 */
	PSSExprType fromTarget(PSSExprType target) {
		return new PSSExprType(this, target);
	}

	/** The type of the assignment target this type takes its bit size from, or null. */
	PSSExprType target() {
		return m_target;
	}

	/**
	 * Table 22, '?:': the larger type of the two numeric operands (Section 8.5.8: the
	 * first operand is of Boolean type).
	 */
	public static PSSExprType conditional(PSSExprType then_type, PSSExprType else_type) {
		return larger(then_type, else_type);
	}

	/**
	 * Table 22, '**', which PSSGen rejects: the type of the left operand; the right operand
	 * is self-determined.
	 *
	 * @return the left type, or NONE when an operand is not an integer type
	 */
	public static PSSExprType power(PSSExprType left, PSSExprType right) {
		return left.isInt() && right.isInt() ? left : NONE;
	}

	/**
	 * Table 22, the reduction operators, which PSSGen rejects: bit; the operand is
	 * self-determined.
	 *
	 * @return bit, or NONE when the operand is not an integer type
	 */
	public static PSSExprType reduction(PSSExprType operand) {
		return operand.isInt() ? BIT1 : NONE;
	}

	@Override
	public boolean equals(Object o) {
		if (!(o instanceof PSSExprType))
			return false;
		PSSExprType t = (PSSExprType) o;
		return m_kind == t.m_kind && (m_kind != Kind.INT || (m_width == t.m_width && m_signed == t.m_signed));
	}

	@Override
	public int hashCode() {
		return m_kind == Kind.INT ? m_width * 2 + (m_signed ? 1 : 0) : -1 - m_kind.ordinal();
	}

	/** int[N], bit[N], bool or none. */
	@Override
	public String toString() {
		switch (m_kind) {
			case INT:
				return (m_signed ? "int[" : "bit[") + m_width + "]";
			case BOOL:
				return "bool";
			case FLOAT:
				return "float";
			default:
				return "none";
		}
	}
}
