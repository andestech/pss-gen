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
 * bit if it is signed, and at least 65 bits where 4.6.1 says at least 32, so that a 64-bit
 * unsigned value is positive (README, Known limitations). The digits of an unsized
 * number give its value, so it is never negative.
 *
 * A sized number keeps the low size bits of the value of its digits ("truncated from the
 * left"); a signed one is then the two's-complement value of those bits, so 4'sd12 is -4.
 * 4.6.1 pads an unsigned number smaller than the size with zeros and sign-extends a signed
 * one by the leftmost bit of the original number. The original number of a hexadecimal,
 * octal or binary number has the bits its digits give, 4, 3 and 1 per digit, every digit
 * written counted, a leading zero too: 8'shF is -1, 8'sh0F 15, 8'sb101 -3, 8'sb0101 5 and
 * 8'so17 15. Decimal digits give no bits, so a decimal number is padded with zeros and is
 * negative only when bit size-1 is set: 8'sd12 is 12 and 8'sd200 -56. 4.6.1 does not say
 * how many bits the digits of the original number have; these widths are PSSGen's reading.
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
		PSSVal val = based(text, "[bB]\\s*([01_]+)", 2);
		if (val == null) PSSMessage.Fatal("'" + text + "' is not base based binary number");
		return val;
	}
	public static PSSVal newBasedOctNumber(String text) {
		PSSVal val = based(text, "[oO]\\s*([0-7_]+)", 8);
		if (val == null) PSSMessage.Fatal("'" + text + "' is not base based octal number");
		return val;
	}
	public static PSSVal newBasedDecNumber(String text) {
		PSSVal val = based(text, "[dD]\\s*([0-9_]+)", 10);
		if (val == null) PSSMessage.Fatal("'" + text + "' is not base based decimal number");
		return val;
	}
	public static PSSVal newBasedHexNumber(String text) {
		PSSVal val = based(text, "[hH]\\s*([0-9a-fA-F_]+)", 16);
		if (val == null) PSSMessage.Fatal("'" + text + "' is not base based hexadecimal number");
		return val;
	}

	/**
	 * The value of a based number such as 64'hE050_0000, 'sd2, 1_6'hFFFF or 8'h F, or null when
	 * text is not one. The size is a decimal number, so it may hold underscores like any number;
	 * white space may stand between the base format and the digits (PSS 3.1 Section 4.6.1).
	 */
	private static PSSVal based(String text, String digits, int radix) {
		Matcher m = Pattern.compile("^([0-9_]*)'([sS]?)" + digits + "$").matcher(text);
		if (!m.find()) return null;
		boolean sign    = !m.group(2).isEmpty();
		String number_s = m.group(3).replaceAll("_", "");
		BigInteger val  = new BigInteger(number_s, radix);
		BigInteger size = sizeOf(text);
		if (size == null) return unsized(val, sign);
		if (size.compareTo(BigInteger.valueOf(MAX_SIZE)) > 0)
			PSSMessage.Fatal("'" + text + "' has a size larger than " + MAX_SIZE);
		return sized(val, (long) number_s.length() * bitsPerDigit(radix), size.intValue(), sign);
	}

	/**
	 * The bits one digit of radix gives: 4 for hexadecimal, 3 for octal, 1 for binary, and 0
	 * for decimal, whose digits have no bit width.
	 */
	private static int bitsPerDigit(int radix) {
		switch (radix) {
			case 16: return 4;
			case 8:  return 3;
			case 2:  return 1;
			default: return 0;
		}
	}

	private static PSSVal unsized(BigInteger val, boolean sign) {
		int needed = val.bitLength() + (sign ? 1 : 0);
		return new PSSIntVal(val, Math.max(PSSIntModel.UNSIZED_NUMBER_SIZE, needed), sign);
	}

	/**
	 * The size bits of val read as the type of a number of that size, where val has digits
	 * of digit_bits bits (0 for decimal digits). With s, digits narrower than the size are
	 * sign-extended by their leftmost bit, bit digit_bits-1. Only digits that need more bits
	 * than the size are masked, and with s only bit digit_bits-1 or bit size-1 decides the
	 * sign, so a large size builds no value of that many bits.
	 */
	private static PSSVal sized(BigInteger val, long digit_bits, int width, boolean sign) {
		if (sign && digit_bits > 0 && digit_bits < width && val.testBit((int) digit_bits - 1))
			return new PSSIntVal(val.subtract(BigInteger.ONE.shiftLeft((int) digit_bits)),
				width, sign);
		BigInteger bits = val.bitLength() > width ? val.and(BigInteger.ONE.shiftLeft(width).subtract(BigInteger.ONE)) : val;
		if (sign && bits.testBit(width - 1)) bits = bits.subtract(BigInteger.ONE.shiftLeft(width));
		return new PSSIntVal(bits, width, sign);
	}
}
