package pssgen.inst;

import static org.junit.jupiter.api.Assertions.*;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;

import pssgen.expr.PSSPrimaryExpression;
import pssgen.model.PSSArrayModel;
import pssgen.model.PSSIntModel;
import pssgen.model.PSSListModel;
import pssgen.util.PSSException;
import pssgen.util.PSSRun;
import pssgen.value.PSSIntVal;

/**
 * The elements of a list are named after the list and their index, as array elements are,
 * and keep that name through the changes of the list; elements of another collection that a
 * conversion puts into a list keep their own names. A list that a solve randomizes is not
 * modified until the solve ends (PSS 3.1 Section 7.9.3.4).
 */
class ListElementTest {

	private static final PSSIntModel INT = new PSSIntModel(32, true);

	private static PSSListInst intList(String id, int... values) {
		PSSListInst l = new PSSListInst(id, new PSSListModel(INT));
		for (int v : values)
			l.pushBack(new PSSIntVal(v));
		return l;
	}

	private static List<String> names(PSSListInst l) {
		List<String> res = new ArrayList<String>();
		for (PSSInst e : l.elements())
			res.add(e.getId());
		return res;
	}

	private static List<String> names(PSSArrayInst a) {
		List<String> res = new ArrayList<String>();
		for (PSSInst e : a.elements())
			res.add(e.getId());
		return res;
	}

	private static List<Integer> values(PSSListInst l) {
		List<Integer> res = new ArrayList<Integer>();
		for (PSSInst e : l.elements())
			res.add(e.toVal().toInt());
		return res;
	}

	@Test
	void elementsAreNamedInIndexOrder() {
		PSSListInst l = intList("l", 1, 2, 3);
		assertEquals(List.of("l[0]", "l[1]", "l[2]"), names(l));
	}

	@Test
	void insertRenamesTheFollowingElements() {
		PSSListInst l = intList("l", 1, 2, 3);
		l.insert(1, new PSSIntVal(9));
		assertEquals(List.of(1, 9, 2, 3), values(l));
		assertEquals(List.of("l[0]", "l[1]", "l[2]", "l[3]"), names(l));
		l.pushFront(new PSSIntVal(8));
		assertEquals(List.of("l[0]", "l[1]", "l[2]", "l[3]", "l[4]"), names(l));
	}

	@Test
	void deleteAndPopFrontRenameTheFollowingElements() {
		PSSListInst l = intList("l", 1, 2, 3, 4);
		l.delete(1);
		assertEquals(List.of(1, 3, 4), values(l));
		assertEquals(List.of("l[0]", "l[1]", "l[2]"), names(l));
		l.popFront();
		assertEquals(List.of(3, 4), values(l));
		assertEquals(List.of("l[0]", "l[1]"), names(l));
	}

	@Test
	void shuffleRenamesTheElements() {
		PSSListInst l = intList("l", 1, 2, 3, 4, 5);
		PSSRun run = new PSSRun(new PrintStream(new ByteArrayOutputStream(), true, StandardCharsets.UTF_8));
		run.random().initRandom(1);
		l.setRun(run);
		l.shuffle();
		assertEquals(List.of("l[0]", "l[1]", "l[2]", "l[3]", "l[4]"), names(l));
	}

	@Test
	void nestedListElementsFollowTheirList() {
		PSSListModel inner = new PSSListModel(INT);
		PSSListInst ll = new PSSListInst("ll", new PSSListModel(inner));
		ll.pushBack(intList("x", 1).toVal());
		ll.pushBack(intList("x", 2, 3).toVal());
		assertEquals(List.of("ll[1][0]", "ll[1][1]"), names((PSSListInst) ll.elements().get(1)));
		ll.delete(0);
		PSSListInst first = (PSSListInst) ll.elements().get(0);
		assertEquals("ll[0]", first.getId());
		assertEquals(List.of("ll[0][0]", "ll[0][1]"), names(first));
	}

	@Test
	void nestedArrayElementsFollowTheirList() {
		PSSArrayModel pair = new PSSArrayModel(INT, new PSSPrimaryExpression(new PSSIntVal(2)));
		PSSListInst la = new PSSListInst("la", new PSSListModel(pair));
		la.pushBack(PSSArrayInst.ofElementDataType("x", INT, 2, false).toVal());
		la.pushBack(PSSArrayInst.ofElementDataType("x", INT, 2, false).toVal());
		la.popFront();
		PSSArrayInst first = (PSSArrayInst) la.elements().get(0);
		assertEquals("la[0]", first.getId());
		assertEquals(List.of("la[0][0]", "la[0][1]"), names(first));
	}

	@Test
	void elementsOfAConvertedArrayKeepTheirNames() {
		PSSArrayModel pair = new PSSArrayModel(INT, new PSSPrimaryExpression(new PSSIntVal(2)));
		PSSArrayInst a = PSSArrayInst.ofElementDataType("a", pair, 3, false);
		PSSListInst l = a.toList();
		l.delete(0);
		assertEquals(List.of("a[1]", "a[2]"), names(l));
		assertEquals(List.of("a[1][0]", "a[1][1]"), names((PSSArrayInst) l.elements().get(0)));
	}

	@Test
	void theListIsNotModifiedWhileItIsRandomized() {
		PSSListInst l = intList("l", 1, 2);
		l.markRandomized(true);
		PSSException e = assertThrows(PSSException.class, () -> l.pushBack(new PSSIntVal(3)));
		assertEquals("PSS 3.1 Section 7.9.3.4", e.getID());
		assertEquals("Rand list 'l' shall not be modified while it is randomized: 'push_back'", e.getMessage());
		assertThrows(PSSException.class, () -> l.delete(0));
		assertThrows(PSSException.class, () -> l.clear());
		assertThrows(PSSException.class, () -> l.shuffle());
		assertThrows(PSSException.class, () -> l.assign(intList("x", 7, 8).toVal()));
		assertEquals(List.of(1, 2), values(l));
		l.markRandomized(false);
		l.pushBack(new PSSIntVal(3));
		assertEquals(List.of(1, 2, 3), values(l));
	}
}
