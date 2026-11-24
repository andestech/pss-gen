package pssgen.value;

import java.util.regex.Pattern;
import java.util.regex.Matcher;
import java.math.*;

import pssgen.model.PSSIntModel;
import pssgen.util.PSSMessage;

/**
 * Integer literal constants (PSS 3.1 Section 4.6.1) with the types of Table 21.
 *
 * Simple decimal and octal numbers without the size and the base format are signed; unsized
 * unbased hexadecimal and binary numbers are unsigned; a number with a base format is signed
 * only if the s designator is included.
 *
 * An unsized number has the minimum width needed to represent its value, including a sign
 * bit if it is signed, and at least 65 bits where 4.6.1 says at least 32, as int is 65 bits
 * in PSSGen (README, Known limitations) and 32 bits in the LRM. The digits of an unsized
 * number give its value, so it is never negative.
 *
 * A sized number keeps the low size bits of the value of its digits ("truncated from the
 * left"); a signed one is then the two's-complement value of those bits, so 4'sd12 is -4.
 * When the size is larger than the digits need, the value is padded to the left with zeros,
 * as Verilog does: 8'shF is 15 and 8'sb101 is 5. 4.6.1 sign-extends a signed number that is
 * smaller than the size by the leftmost bit of the original number, and does not say how
 * many bits the digits have. Read by the width of the digits, 8'shF would be -1, 8'sb101 -3
 * and 8'sb0101 5, so the value would depend on leading zeros, and decimal digits have no bit
 * width.
 */
public class PSSNumber {

	/**
	 * The largest size of a based number. A value of this many bits is stored, shifted,
	 * printed and drawn within seconds, also when it is all ones; the visitor reports a
	 * larger size with its location.
	 */
	public static final int MAX_SIZE = 1 << 24;

	/**
	 * The size of the based number text, e.g. 16 for 1_6'hFFFF, or null when text has no
	 * size.
	 */
	public static BigInteger sizeOf(String text) {
		int quote = text.indexOf('\'');
		String size = quote < 0 ? "" : text.substring(0, quote).replace("_", "");
		return size.isEmpty() ? null : new BigInteger(size);
	}

	public static PSSVal newBinNumber(String text) {
		Pattern pattern = Pattern.compile("0[bB]([01_]+)");
		Matcher m = pattern.matcher(text);
		if (m.find()) {
			String number_s = m.group(1).replaceAll("_", "");
			return unsized(new BigInteger(number_s, 2), false);
		}
		PSSMessage.Fatal("'" + text + "' is not binary number");
		return null;
	}
	public static PSSVal newOctNumber(String text) {
		Pattern pattern = Pattern.compile("0([0-7_]*)");
		Matcher m = pattern.matcher(text);
		if (m.find()) {
			String number_s = m.group(1).replaceAll("_", "");
			if (number_s.equals("")) number_s = "0";
			return unsized(new BigInteger(number_s, 8), true);
		}
		PSSMessage.Fatal("'" + text + "' is not otcal number");
		return null;
	}
	public static PSSVal newDecNumber(String text) {
		Pattern pattern = Pattern.compile("([1-9][0-9_]*)");
		Matcher m = pattern.matcher(text);
		if (m.find()) {
			String number_s = m.group(1).replaceAll("_", "");
			return unsized(new BigInteger(number_s, 10), true);
		}
		PSSMessage.Fatal("'" + text + "' is not decimal number");
		return null;
	}
	public static PSSVal newHexNumber(String text) {
		Pattern pattern = Pattern.compile("0[xX]([0-9a-fA-F_]+)");
		Matcher m = pattern.matcher(text);
		if (m.find()) {
			String number_s = m.group(1).replaceAll("_", "");
			return unsized(new BigInteger(number_s, 16), false);
		}
		PSSMessage.Fatal("'" + text + "' is not hexadecimal number");
		return null;
	}
	public static PSSVal newBasedBinNumber(String text) {
		PSSVal val = based(text, "[bB]([01_]+)", 2);
		if (val == null) PSSMessage.Fatal("'" + text + "' is not base based binary number");
		return val;
	}
	public static PSSVal newBasedOctNumber(String text) {
		PSSVal val = based(text, "[oO]([0-7_]+)", 8);
		if (val == null) PSSMessage.Fatal("'" + text + "' is not base based octal number");
		return val;
	}
	public static PSSVal newBasedDecNumber(String text) {
		PSSVal val = based(text, "[dD]([0-9_]+)", 10);
		if (val == null) PSSMessage.Fatal("'" + text + "' is not base based decimal number");
		return val;
	}
	public static PSSVal newBasedHexNumber(String text) {
		PSSVal val = based(text, "[hH]([0-9a-fA-F_]+)", 16);
		if (val == null) PSSMessage.Fatal("'" + text + "' is not base based hexadecimal number");
		return val;
	}

	/**
	 * The value of a based number such as 64'hE050_0000, 'sd2 or 1_6'hFFFF, or null when text
	 * is not one. The size is a decimal number, so it may hold underscores like any number.
	 */
	private static PSSVal based(String text, String digits, int radix) {
		Matcher m = Pattern.compile("^([0-9_]*)'([sS]?)" + digits + "$").matcher(text);
		if (!m.find()) return null;
		boolean sign    = !m.group(2).isEmpty();
		BigInteger val  = new BigInteger(m.group(3).replaceAll("_", ""), radix);
		BigInteger size = sizeOf(text);
		if (size == null) return unsized(val, sign);
		if (size.compareTo(BigInteger.valueOf(MAX_SIZE)) > 0)
			PSSMessage.Fatal("'" + text + "' has a size larger than " + MAX_SIZE);
		return sized(val, size.intValue(), sign);
	}

	private static PSSVal unsized(BigInteger val, boolean sign) {
		int needed = val.bitLength() + (sign ? 1 : 0);
		return new PSSIntVal(val, Math.max(PSSIntModel.DEFAULT_INT_SIZE, needed), sign);
	}

	/**
	 * The size bits of val read as the type of a number of that size. Only digits that need
	 * more bits than the size are masked, and with s only bit size-1 decides the sign, so a
	 * large size builds no value of that many bits.
	 */
	private static PSSVal sized(BigInteger val, int width, boolean sign) {
		BigInteger bits = val.bitLength() > width ? val.and(BigInteger.ONE.shiftLeft(width).subtract(BigInteger.ONE)) : val;
		if (sign && bits.testBit(width - 1)) bits = bits.subtract(BigInteger.ONE.shiftLeft(width));
		return new PSSIntVal(bits, width, sign);
	}
}
