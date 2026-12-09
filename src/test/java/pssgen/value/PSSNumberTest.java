package pssgen.value;

import static org.junit.jupiter.api.Assertions.*;

import java.math.BigInteger;

import org.junit.jupiter.api.Test;

import pssgen.model.PSSIntModel;
import pssgen.util.PSSException;

/**
 * Integer literal constants (PSS 3.1 Section 4.6.1): value, width and signedness of each
 * form, with the floor of unsized numbers at 65 bits (README, Known limitations).
 */
class PSSNumberTest {

	private static final BigInteger TWO_64 = BigInteger.ONE.shiftLeft(64);

	private static void check(PSSVal val, String value, int width, boolean sign) {
		PSSIntModel model = (PSSIntModel) val.getTypeModel();
		assertEquals(new BigInteger(value), val.toBigInteger(), "value");
		assertEquals(width, model.getSize(), "width");
		assertEquals(sign, model.isSigned(), "signedness");
	}

	@Test
	void unbasedNumbers() {
		check(PSSNumber.newDecNumber("12"), "12", 65, true);
		check(PSSNumber.newDecNumber("1_000"), "1000", 65, true);
		check(PSSNumber.newOctNumber("014"), "12", 65, true);
		check(PSSNumber.newOctNumber("0"), "0", 65, true);
		check(PSSNumber.newHexNumber("0xC"), "12", 65, false);
		check(PSSNumber.newBinNumber("0b1100"), "12", 65, false);
		check(PSSNumber.newHexNumber("0XC"), "12", 65, false);
		check(PSSNumber.newBinNumber("0B1100"), "12", 65, false);
	}

	@Test
	void baseLettersMayBeUpperCase() {
		check(PSSNumber.newBasedHexNumber("8'SH80"), "-128", 8, true);
		check(PSSNumber.newBasedBinNumber("4'B1010"), "10", 4, false);
		check(PSSNumber.newBasedDecNumber("4'D12"), "12", 4, false);
		check(PSSNumber.newBasedOctNumber("6'O77"), "63", 6, false);
	}

	@Test
	void whiteSpaceMayFollowTheBase() {
		check(PSSNumber.newBasedHexNumber("8'h F"), "15", 8, false);
		check(PSSNumber.newBasedHexNumber("8'sh\n F"), "-1", 8, true);
		check(PSSNumber.newBasedDecNumber("'d 12"), "12", 65, false);
		check(PSSNumber.newBasedBinNumber("4'b\t1010"), "10", 4, false);
	}

	@Test
	void unsizedBasedNumbersAreUnsignedWithoutS() {
		check(PSSNumber.newBasedDecNumber("'d12"), "12", 65, false);
		check(PSSNumber.newBasedOctNumber("'o14"), "12", 65, false);
		check(PSSNumber.newBasedHexNumber("'hC"), "12", 65, false);
		check(PSSNumber.newBasedBinNumber("'b1100"), "12", 65, false);
		check(PSSNumber.newBasedDecNumber("'sd12"), "12", 65, true);
		check(PSSNumber.newBasedOctNumber("'so14"), "12", 65, true);
		check(PSSNumber.newBasedHexNumber("'SHC"), "12", 65, true);
		check(PSSNumber.newBasedBinNumber("'sb1100"), "12", 65, true);
	}

	@Test
	void unsizedSignedNumbersAreNotNegative() {
		check(PSSNumber.newBasedHexNumber("'shFF"), "255", 65, true);
		check(PSSNumber.newBasedHexNumber("'shFFFF_FFFF_FFFF_FFFF"), "18446744073709551615", 65, true);
	}

	@Test
	void unsizedNumbersWiderThan65BitsHaveTheMinimumWidth() {
		check(PSSNumber.newDecNumber("18446744073709551615"), "18446744073709551615", 65, true);
		check(PSSNumber.newDecNumber("18446744073709551616"), TWO_64.toString(), 66, true);
		check(PSSNumber.newHexNumber("0x1_FFFF_FFFF_FFFF_FFFF"), "36893488147419103231", 65, false);
		check(PSSNumber.newHexNumber("0x3_FFFF_FFFF_FFFF_FFFF"), "73786976294838206463", 66, false);
		check(PSSNumber.newBasedHexNumber("'sh1_FFFF_FFFF_FFFF_FFFF"), "36893488147419103231", 66, true);
		check(PSSNumber.newBinNumber("0b1" + "0".repeat(99)), BigInteger.ONE.shiftLeft(99).toString(), 100, false);
		check(PSSNumber.newBasedBinNumber("'sb1" + "0".repeat(65)), BigInteger.ONE.shiftLeft(65).toString(), 67, true);
		check(PSSNumber.newBasedOctNumber("'so1" + "0".repeat(22)), BigInteger.ONE.shiftLeft(66).toString(), 68, true);
	}

	@Test
	void sizedSignedNumbersAreTwosComplement() {
		check(PSSNumber.newBasedDecNumber("4'sd12"), "-4", 4, true);
		check(PSSNumber.newBasedHexNumber("8'sh80"), "-128", 8, true);
		check(PSSNumber.newBasedHexNumber("8'sh7F"), "127", 8, true);
		check(PSSNumber.newBasedBinNumber("3'sb101"), "-3", 3, true);
		check(PSSNumber.newBasedOctNumber("6'so77"), "-1", 6, true);
		check(PSSNumber.newBasedBinNumber("1'sb1"), "-1", 1, true);
		check(PSSNumber.newBasedHexNumber("16'shFFFF"), "-1", 16, true);
		check(PSSNumber.newBasedHexNumber("65'sh1_FFFF_FFFF_FFFF_FFFF"), "-1", 65, true);
		check(PSSNumber.newBasedHexNumber("66'sh2_0000_0000_0000_0000"), BigInteger.ONE.shiftLeft(65).negate().toString(), 66, true);
	}

	@Test
	void sizedNumbersAreTruncatedFromTheLeft() {
		check(PSSNumber.newBasedDecNumber("4'sd31"), "-1", 4, true);
		check(PSSNumber.newBasedHexNumber("4'shFF"), "-1", 4, true);
		check(PSSNumber.newBasedHexNumber("4'sh10"), "0", 4, true);
		check(PSSNumber.newBasedDecNumber("4'd31"), "15", 4, false);
		check(PSSNumber.newBasedHexNumber("4'hFF"), "15", 4, false);
		check(PSSNumber.newBasedHexNumber("65'h3_FFFF_FFFF_FFFF_FFFF"), "36893488147419103231", 65, false);
		check(PSSNumber.newBasedOctNumber("4'o777"), "15", 4, false);
		check(PSSNumber.newBasedOctNumber("4'so777"), "-1", 4, true);
	}

	@Test
	void sizedNumbersWhoseDigitsNeedTheSizeAreKept() {
		check(PSSNumber.newBasedHexNumber("64'hFFFF_FFFF_FFFF_FFFF"), "18446744073709551615", 64, false);
		check(PSSNumber.newBasedDecNumber("4'd12"), "12", 4, false);
		check(PSSNumber.newBasedDecNumber("16'd65_535"), "65535", 16, false);
		check(PSSNumber.newBasedDecNumber("8'sd2_55"), "-1", 8, true);
	}

	/**
	 * A signed hexadecimal, octal or binary number whose digits are narrower than the size
	 * is sign-extended by the leftmost bit of its digits, 4, 3 and 1 bits per digit.
	 */
	@Test
	void signedNumbersNarrowerThanTheSizeAreSignExtended() {
		check(PSSNumber.newBasedHexNumber("8'shF"), "-1", 8, true);
		check(PSSNumber.newBasedHexNumber("8'sh7"), "7", 8, true);
		check(PSSNumber.newBasedHexNumber("8'sh8"), "-8", 8, true);
		check(PSSNumber.newBasedHexNumber("12'shFF"), "-1", 12, true);
		check(PSSNumber.newBasedBinNumber("8'sb101"), "-3", 8, true);
		check(PSSNumber.newBasedOctNumber("8'so7"), "-1", 8, true);
		check(PSSNumber.newBasedOctNumber("8'so4"), "-4", 8, true);
		check(PSSNumber.newBasedOctNumber("8'so17"), "15", 8, true);
		check(PSSNumber.newBasedHexNumber("66'sh1"), "1", 66, true);
		check(PSSNumber.newBasedHexNumber("66'shF"), "-1", 66, true);
		check(PSSNumber.newBasedHexNumber("128'sh8"), "-8", 128, true);
		check(PSSNumber.newBasedHexNumber("1_6'shF"), "-1", 16, true);
	}

	/** Every digit written gives bits, a leading zero too; an underscore gives none. */
	@Test
	void leadingZerosAreDigitsAndUnderscoresAreNot() {
		check(PSSNumber.newBasedHexNumber("8'sh0F"), "15", 8, true);
		check(PSSNumber.newBasedHexNumber("12'sh0FF"), "255", 12, true);
		check(PSSNumber.newBasedBinNumber("8'sb0101"), "5", 8, true);
		check(PSSNumber.newBasedHexNumber("8'sh0_F"), "15", 8, true);
		check(PSSNumber.newBasedHexNumber("12'shF_F"), "-1", 12, true);
		check(PSSNumber.newBasedBinNumber("8'sb1_01"), "-3", 8, true);
		check(PSSNumber.newBasedOctNumber("8'so1_7"), "15", 8, true);
	}

	@Test
	void signAndBaseLettersMayBeUpperCaseWhenSignExtended() {
		check(PSSNumber.newBasedHexNumber("8'SHF"), "-1", 8, true);
		check(PSSNumber.newBasedHexNumber("8'ShF"), "-1", 8, true);
		check(PSSNumber.newBasedHexNumber("8'sHF"), "-1", 8, true);
		check(PSSNumber.newBasedBinNumber("8'SB101"), "-3", 8, true);
		check(PSSNumber.newBasedOctNumber("8'SO7"), "-1", 8, true);
	}

	/** Digits as wide as the size or wider are truncated from the left, then two's complement. */
	@Test
	void signedNumbersAsWideAsTheSizeOrWiderAreNotExtended() {
		check(PSSNumber.newBasedHexNumber("16'sh8000"), "-32768", 16, true);
		check(PSSNumber.newBasedHexNumber("8'sh80"), "-128", 8, true);
		check(PSSNumber.newBasedHexNumber("8'sh180"), "-128", 8, true);
		check(PSSNumber.newBasedHexNumber("4'shFF"), "-1", 4, true);
		check(PSSNumber.newBasedBinNumber("8'sb11111111"), "-1", 8, true);
	}

	/** Decimal digits have no bit width: the value is padded with zeros (PSSGen's reading). */
	@Test
	void signedDecimalNumbersArePaddedWithZeros() {
		check(PSSNumber.newBasedDecNumber("8'sd12"), "12", 8, true);
		check(PSSNumber.newBasedDecNumber("4'sd12"), "-4", 4, true);
		check(PSSNumber.newBasedDecNumber("8'sd200"), "-56", 8, true);
		check(PSSNumber.newBasedDecNumber("8'sd9"), "9", 8, true);
	}

	@Test
	void unsignedNumbersArePaddedWithZeros() {
		check(PSSNumber.newBasedHexNumber("8'hF"), "15", 8, false);
		check(PSSNumber.newBasedBinNumber("8'b101"), "5", 8, false);
		check(PSSNumber.newBasedOctNumber("8'o7"), "7", 8, false);
		check(PSSNumber.newBasedHexNumber("128'h1"), "1", 128, false);
		check(PSSNumber.newBasedHexNumber("128'h8"), "8", 128, false);
	}

	@Test
	void unsizedSignedNumbersAreNotSignExtended() {
		check(PSSNumber.newBasedHexNumber("'shF"), "15", 65, true);
		check(PSSNumber.newBasedBinNumber("'sb101"), "5", 65, true);
		check(PSSNumber.newBasedOctNumber("'so7"), "7", 65, true);
	}

	@Test
	void sizeMayHoldUnderscores() {
		check(PSSNumber.newBasedHexNumber("1_6'hFFFF"), "65535", 16, false);
		check(PSSNumber.newBasedDecNumber("1_0'sd1023"), "-1", 10, true);
	}

	@Test
	void sizeOfReadsTheSize() {
		assertEquals(BigInteger.valueOf(16), PSSNumber.sizeOf("1_6'hFFFF"));
		assertEquals(new BigInteger("99999999999"), PSSNumber.sizeOf("99999999999'd1"));
		assertNull(PSSNumber.sizeOf("'hF"));
		assertNull(PSSNumber.sizeOf("12"));
	}

	@Test
	void sizeUpToTheLargestIsTaken() {
		assertEquals(1 << 24, PSSNumber.MAX_SIZE);
		check(PSSNumber.newBasedHexNumber("16777216'h1"), "1", PSSNumber.MAX_SIZE, false);
		check(PSSNumber.newBasedHexNumber("16777216'sh8"), "-8", PSSNumber.MAX_SIZE, true);
		check(PSSNumber.newBasedHexNumber("16777216'sh7"), "7", PSSNumber.MAX_SIZE, true);
		check(PSSNumber.newBasedBinNumber("16777216'sb1"), "-1", PSSNumber.MAX_SIZE, true);
		assertThrows(PSSException.class, () -> PSSNumber.newBasedHexNumber("16777217'h1"));
		assertThrows(PSSException.class, () -> PSSNumber.newBasedHexNumber("2147483648'h1"));
	}
}
