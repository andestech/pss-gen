package pssgen.expr;

import java.math.BigInteger;

import pssgen.util.PSSMessage;
import pssgen.value.PSSBoolVal;
import pssgen.value.PSSIntVal;
import pssgen.value.PSSVal;

/**
 * The integer operators of PSS 3.1 Section 8.5 at an integer type p of Section 8.7.1.
 * The operands are values of type p (see {@link #extend}); the operation is done on the
 * unbounded values and the result is wrapped to p: its low p.width() bits, read as two's
 * complement when p is signed. The wrap is done here for every width, so no result
 * depends on whether the PSSIntVal constructor masks a value of its model. A result is a
 * PSSIntVal whose model is that of p.
 */
public final class PSSTypedArith {

	/** the operators whose operands are both at the type of the expression */
	public enum Op {
		ADD, SUB, MUL, DIV, MOD, AND, OR, XOR
	}

	/** the relational and equality operators */
	public enum Rel {
		EQ, NE, LT, LE, GT, GE
	}

	private PSSTypedArith() {
	}

	/**
	 * The low p.width() bits of v, read as two's complement when p is signed: the value
	 * of type p that v is truncated to (PSS 3.1 Section 8.7.2).
	 *
	 * @throws IllegalArgumentException when p is not an integer type
	 */
	public static BigInteger wrap(BigInteger v, PSSExprType p) {
		if (!p.isInt())
			throw new IllegalArgumentException("no integer type: " + p);
		int w = p.width();
		BigInteger bits = v.and(BigInteger.ONE.shiftLeft(w).subtract(BigInteger.ONE));
		return p.isSigned() && bits.testBit(w - 1) ? bits.subtract(BigInteger.ONE.shiftLeft(w)) : bits;
	}

	/** v wrapped to p, as a value of type p. */
	public static PSSIntVal at(BigInteger v, PSSExprType p) {
		return new PSSIntVal(wrap(v, p), p.model());
	}

	/**
	 * PSS 3.1 Section 8.7.1: the value v of an operand of type from, converted to the
	 * propagated type to: "if the propagated type is signed, the value shall be
	 * sign-extended to the propagated bit size; if the propagated type is unsigned, the
	 * value shall be zero-extended". v is first read as a value of from (its low
	 * from.width() bits). A signed from is then sign-extended under a signed to and
	 * zero-extended under an unsigned to; an unsigned from is zero-extended under either,
	 * so its value is kept. The type an operand is converted to is signed only when that
	 * operand is: Table 22 propagates a signed type only to operands that are all signed,
	 * the amount of a shift and the operand of a cast are not converted to the type of the
	 * node, and Section 8.7.2 keeps the signedness of the source. So an unsigned from under
	 * a signed to comes only from a caller that chooses its own to. A narrower to keeps
	 * the low bits.
	 *
	 * @throws IllegalArgumentException when from or to is not an integer type
	 */
	public static PSSIntVal extend(BigInteger v, PSSExprType from, PSSExprType to) {
		if (!from.isInt() || !to.isInt())
			throw new IllegalArgumentException("no integer types: " + from + ", " + to);
		BigInteger bits = wrap(v, to.isSigned() ? from : PSSExprType.of(from.width(), false));
		return at(bits, to);
	}

	/**
	 * l op r at p. A division or modulus by zero is the error of PSSIntVal.Div and
	 * PSSIntVal.Mod, which quotes the converted left operand.
	 */
	public static PSSIntVal apply(Op op, PSSVal l, PSSVal r, PSSExprType p) {
		PSSIntVal a = at(l.toBigInteger(), p);
		PSSIntVal b = at(r.toBigInteger(), p);
		BigInteger x = a.toBigInteger();
		BigInteger y = b.toBigInteger();
		BigInteger res;
		switch (op) {
			case ADD:
				res = x.add(y);
				break;
			case SUB:
				res = x.subtract(y);
				break;
			case MUL:
				res = x.multiply(y);
				break;
			case DIV:
				res = a.Div(b).toBigInteger();
				break;
			case MOD:
				res = a.Mod(b).toBigInteger();
				break;
			case AND:
				res = x.and(y);
				break;
			case OR:
				res = x.or(y);
				break;
			default:
				res = x.xor(y);
				break;
		}
		return at(res, p);
	}

	/** -v at p. */
	public static PSSIntVal negate(PSSVal v, PSSExprType p) {
		return at(wrap(v.toBigInteger(), p).negate(), p);
	}

	/** ~v at p. */
	public static PSSIntVal not(PSSVal v, PSSExprType p) {
		return at(wrap(v.toBigInteger(), p).not(), p);
	}

	/**
	 * v << n at p (PSS 3.1 Section 8.5.7). An amount of p.width() or more gives 0; the
	 * amount is not narrowed to a Java int. A negative amount is an error.
	 */
	public static PSSIntVal shiftLeft(PSSVal v, BigInteger n, PSSExprType p) {
		checkAmount(n);
		if (n.compareTo(BigInteger.valueOf(p.width())) >= 0)
			return at(BigInteger.ZERO, p);
		return at(wrap(v.toBigInteger(), p).shiftLeft(n.intValue()), p);
	}

	/**
	 * v >> n at p, arithmetic for a signed p (PSS 3.1 Section 8.5.7). An amount of
	 * p.width() or more gives -1 for a negative value of a signed p and 0 otherwise. A
	 * negative amount is an error.
	 */
	public static PSSIntVal shiftRight(PSSVal v, BigInteger n, PSSExprType p) {
		checkAmount(n);
		BigInteger x = wrap(v.toBigInteger(), p);
		if (n.compareTo(BigInteger.valueOf(p.width())) >= 0)
			return at(x.signum() < 0 ? BigInteger.ONE.negate() : BigInteger.ZERO, p);
		return at(x.shiftRight(n.intValue()), p);
	}

	/** the error of PSSIntVal.LeftShift and RightShift for a negative amount */
	private static void checkAmount(BigInteger n) {
		if (n.signum() < 0)
			PSSMessage.Error("PSS 3.1 Section 8.5.7 Shift operators", "shift operand should not be negative value: " + n);
	}

	/** l rel r, both converted to p, compared as values of p. */
	public static PSSBoolVal compare(Rel rel, PSSVal l, PSSVal r, PSSExprType p) {
		int c = wrap(l.toBigInteger(), p).compareTo(wrap(r.toBigInteger(), p));
		boolean res;
		switch (rel) {
			case EQ:
				res = c == 0;
				break;
			case NE:
				res = c != 0;
				break;
			case LT:
				res = c < 0;
				break;
			case LE:
				res = c <= 0;
				break;
			case GT:
				res = c > 0;
				break;
			default:
				res = c >= 0;
				break;
		}
		return PSSBoolVal.valueOf(res);
	}
}
