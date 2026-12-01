package pssgen.solver;

import static org.junit.jupiter.api.Assertions.*;

import java.math.BigInteger;
import java.util.ArrayList;
import java.util.Arrays;

import org.junit.jupiter.api.Test;

import pssgen.inst.PSSInst;
import pssgen.value.PSSRangeVal;

/**
 * PSSDomainMap.joinIn folds the domain map of one constraint into another. The solver
 * assigns and logs the variables of the folded map in its key order, so the order is
 * part of the result.
 */
class PSSDomainMapTest {

	private static PSSIntDomain range(long min, long max) {
		PSSIntDomain d = new PSSIntDomain();
		d.addVal(new PSSRangeVal(BigInteger.valueOf(min), BigInteger.valueOf(max)));
		return d;
	}

	private static PSSInst var(String name) {
		return new PSSInst(name, "int", false);
	}

	/** A shared variable keeps its place and takes the join; new ones follow in their order. */
	@Test
	void joinInKeepsTheOrderAndJoinsTheSharedVariables() {
		PSSInst a = var("a"), b = var("b"), c = var("c"), d = var("d");
		PSSDomainMap m = new PSSDomainMap();
		m.add(a, range(0, 100));
		m.add(b, range(0, 9));
		PSSDomainMap n = new PSSDomainMap();
		n.add(d, range(1, 1));
		n.add(a, range(50, 200));
		n.add(c, range(2, 2));
		m.joinIn(n);
		assertEquals(Arrays.asList(a, b, d, c), new ArrayList<PSSInst>(m.getMap().keySet()));
		assertEquals(range(0, 100).join(range(50, 200)).getText(), m.getMap().get(a).getText());
		assertEquals("{0..9}", m.getMap().get(b).getText());
		assertEquals("{1..1}", m.getMap().get(d).getText());
	}

	/** A variable with no domain in the joined map is not added. */
	@Test
	void joinInSkipsAVariableWithoutADomain() {
		PSSInst a = var("a"), b = var("b");
		PSSDomainMap m = new PSSDomainMap();
		m.add(a, range(0, 3));
		PSSDomainMap n = new PSSDomainMap();
		n.add(b, null);
		m.joinIn(n);
		assertEquals(Arrays.asList(a), new ArrayList<PSSInst>(m.getMap().keySet()));
	}

	/** Two variables of the same name are distinct keys. */
	@Test
	void joinInTellsVariablesApartByIdentity() {
		PSSInst a1 = var("a"), a2 = var("a");
		PSSDomainMap m = new PSSDomainMap();
		m.add(a1, range(0, 3));
		PSSDomainMap n = new PSSDomainMap();
		n.add(a2, range(5, 6));
		m.joinIn(n);
		assertEquals(Arrays.asList(a1, a2), new ArrayList<PSSInst>(m.getMap().keySet()));
		assertEquals("{0..3}", m.getMap().get(a1).getText());
		assertEquals("{5..6}", m.getMap().get(a2).getText());
	}
}
