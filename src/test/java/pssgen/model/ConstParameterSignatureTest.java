package pssgen.model;

import static org.junit.jupiter.api.Assertions.*;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;

import pssgen.util.PSSException;

/**
 * The const qualifier is part of the function signature (PSS 3.1 Section 20.2.3 c)): a
 * redeclaration that drops or adds it is an error, and a parameter prints and compares
 * with it.
 */
class ConstParameterSignatureTest {

	private static final PSSModel LIST = new PSSListModel(new PSSIntModel(32, true));
	private static final PSSModel INT = new PSSIntModel(32, true);

	/** int f(list<int> l, int k), with l const when l_const is true */
	private static PSSFunctionPrototype f(boolean l_const) {
		List<PSSFunctionParameter> params = new ArrayList<PSSFunctionParameter>();
		PSSFunctionParameter l = PSSFunctionParameter.newPlainDataTypeParameter(null, LIST, "l", null);
		params.add(l_const ? l.asConst() : l);
		params.add(PSSFunctionParameter.newPlainDataTypeParameter(null, INT, "k", null));
		return new PSSFunctionPrototype("f", params);
	}

	@Test
	void aRedeclarationWithoutConstIsAnError() {
		PSSException e = assertThrows(PSSException.class, () -> f(true).checkConst(f(false)));
		assertEquals("The redeclaration of function 'f' declares parameter 'l' without the const qualifier, which the"
			+ " original declaration gives it; const is part of the function signature", e.getMessage());
		e = assertThrows(PSSException.class, () -> f(true).checkConst(f(false)));
		assertTrue(e.getMessage().contains("without the const qualifier"), e.getMessage());
	}

	@Test
	void aRedeclarationThatAddsConstIsAnError() {
		PSSException e = assertThrows(PSSException.class, () -> f(false).checkConst(f(true)));
		assertEquals("The redeclaration of function 'f' declares parameter 'l' const, and the original declaration"
			+ " does not; const is part of the function signature", e.getMessage());
	}

	@Test
	void aRedeclarationWithTheSameConstIsLegal() {
		assertDoesNotThrow(() -> f(true).checkConst(f(true)));
		assertDoesNotThrow(() -> f(false).checkConst(f(false)));
	}

	@Test
	void constIsPrintedAndCompared() {
		assertTrue(f(true).hasConstParameter());
		assertFalse(f(false).hasConstParameter());
		assertTrue(f(true).getParameters().get(0).toString().startsWith("const "), f(true).getParameters().get(0).toString());
		assertFalse(f(false).getParameters().get(0).toString().startsWith("const "));
		assertNotEquals(f(true).getParameters().get(0), f(false).getParameters().get(0));
		assertEquals(f(true).getParameters().get(0), f(true).getParameters().get(0));
	}
}
