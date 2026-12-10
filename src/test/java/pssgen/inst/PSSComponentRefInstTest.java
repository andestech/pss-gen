package pssgen.inst;

import static org.junit.jupiter.api.Assertions.*;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import pssgen.cli.PSSGenMain;
import pssgen.model.PSSActionModel;
import pssgen.model.PSSComponentModel;
import pssgen.model.PSSModel;
import pssgen.solver.PSSRefDomain;
import pssgen.solver.PSSSolver;
import pssgen.util.PSSException;
import pssgen.util.PSSRun;
import pssgen.value.PSSRefVal;
import pssgen.value.PSSVal;

/**
 * The component context of a traversed action (PSS 3.1 Sections 11.3.1.1 f) and 13.4.5):
 * the candidates and their order, the instance taken when there is none, the random
 * values drawn, and how a candidate is given up. A traversal with one candidate, or none,
 * draws no random value for comp; with more, the order is drawn once, at the traversal.
 */
class PSSComponentRefInstTest {

	private static final long SEED = 12345;

	private static final String SOURCE = String.join("\n",
		"component c_c {",
		"    action a {",
		"    }",
		"}",
		"component u_c {",
		"    action z {",
		"    }",
		"}",
		"component b_c {",
		"    action y {",
		"    }",
		"}",
		"component holder_c {",
		"    c_c y;",
		"    c_c arr[2];",
		"    action run_a {",
		"    }",
		"}",
		"component pss_top {",
		"    c_c x;",
		"    holder_c h;",
		"    c_c arr[2];",
		"    b_c b;",
		"    action root_a {",
		"    }",
		"}",
		"");

	@TempDir
	Path tmp;

	private PSSRun run;
	private PSSModel model;
	private PSSComponentInst top;

	@BeforeEach
	void build() throws Exception {
		Path in = tmp.resolve("test.pss");
		Files.write(in, SOURCE.getBytes(StandardCharsets.UTF_8));
		run = new PSSRun(new PrintStream(new ByteArrayOutputStream(), true, StandardCharsets.UTF_8));
		run.random().initRandom(SEED);
		ArrayList<String> files = new ArrayList<String>();
		files.add(in.toString());
		model = PSSGenMain.createModel(run, PSSGenMain.parseFiles(run, files));
		PSSComponentModel top_model = ((PSSActionModel) model.findObject("pss_top::root_a")).getComp();
		top = top_model.declInst(top_model.getId(), true, run);
		top.init_down();
		top.init_up();
		run.endConstruction();
	}

	private PSSModel type(String id) {
		return model.findObject(id);
	}

	private static List<String> paths(List<? extends PSSInst> insts) {
		List<String> res = new ArrayList<String>();
		for (PSSInst i : insts)
			res.add(i.componentPath());
		return res;
	}

	private PSSInst find(PSSInst from, String path) {
		PSSInst inst = from;
		for (String id : path.split("\\.")) {
			int bracket = id.indexOf('[');
			if (bracket < 0) {
				inst = inst.findChild(id);
			} else {
				PSSArrayInst arr = (PSSArrayInst) inst.findChild(id.substring(0, bracket));
				inst = arr.elements().get(Integer.parseInt(id.substring(bracket + 1, id.length() - 1)));
			}
		}
		return inst;
	}

	/** The root action, a child of the root component, and an action that it traverses. */
	private PSSActionInst traversed(String action) {
		PSSActionInst root = ((PSSActionModel) model.findObject("pss_top::root_a")).declInst(true);
		top.addInst(root);
		root.chooseContext();
		PSSActionInst sub = ((PSSActionModel) model.findObject(action)).declInst(true);
		root.addInst(sub);
		return sub;
	}

	/** The next value of a fresh random generator with the seed, after the draws given. */
	private static int nextAfter(int... bounds) {
		Random r = new Random(SEED);
		for (int b : bounds)
			r.nextInt(b);
		return r.nextInt(1 << 20);
	}

	private int next() {
		return run.random().getRandomObj().nextInt(1 << 20);
	}

	@Test
	void candidatesAreInDeclarationOrderArraysByIndex() {
		assertEquals(List.of("pss_top.x", "pss_top.h.y", "pss_top.h.arr[0]", "pss_top.h.arr[1]", "pss_top.arr[0]",
			"pss_top.arr[1]"), paths(PSSComponentRefInst.collect(top, type("c_c"))));
		assertEquals(List.of("pss_top.h.y", "pss_top.h.arr[0]", "pss_top.h.arr[1]"),
			paths(PSSComponentRefInst.collect(find(top, "h"), type("c_c"))));
	}

	@Test
	void theStartIsACandidateOfItsOwnType() {
		assertEquals(List.of("pss_top"), paths(PSSComponentRefInst.collect(top, type("pss_top"))));
		assertEquals(List.of("pss_top.h"), paths(PSSComponentRefInst.collect(find(top, "h"), type("holder_c"))));
	}

	@Test
	void noCandidate() {
		assertEquals(List.of(), PSSComponentRefInst.collect(top, type("u_c")));
		assertEquals(List.of(), PSSComponentRefInst.collect(find(top, "h"), type("b_c")));
		assertEquals(List.of(), PSSComponentRefInst.collect(null, type("c_c")));
	}

	@Test
	void fallbackIsTheFirstInstanceInTheTreeElseTheRoot() {
		assertSame(find(top, "b"), PSSComponentRefInst.fallback(find(top, "h"), type("b_c")));
		assertSame(find(top, "x"), PSSComponentRefInst.fallback(find(top, "h.arr[1]"), type("c_c")));
		assertSame(top, PSSComponentRefInst.fallback(find(top, "h"), type("u_c")));
		assertNull(PSSComponentRefInst.fallback(null, type("u_c")));
	}

	@Test
	void elementsOfArraysInTwoComponentsHaveDistinctPaths() {
		PSSInst a = find(top, "arr[0]");
		PSSInst b = find(top, "h.arr[0]");
		assertEquals(a.getId(), b.getId());
		assertEquals("pss_top.arr[0]", a.componentPath());
		assertEquals("pss_top.h.arr[0]", b.componentPath());
	}

	@Test
	void oneCandidateDrawsNothing() {
		PSSActionInst sub = traversed("holder_c::run_a");
		sub.chooseContext();
		sub.comp().randomize();
		sub.comp().getReference();
		sub.comp().randomize();
		sub.comp().getInitDomain();
		assertSame(find(top, "h"), sub.comp().getReference());
		assertFalse(sub.comp().isRandomable());
		assertEquals(nextAfter(), next());
	}

	@Test
	void noCandidateDrawsNothing() {
		PSSActionInst sub = traversed("u_c::z");
		sub.chooseContext();
		sub.comp().randomize();
		sub.comp().getReference();
		sub.comp().randomize();
		sub.comp().toVal();
		assertSame(top, sub.comp().getReference());
		assertEquals(List.of(), sub.comp().candidates());
		assertEquals(nextAfter(), next());
	}

	@Test
	void theRootActionDrawsNothing() {
		PSSActionInst root = ((PSSActionModel) model.findObject("pss_top::root_a")).declInst(true);
		top.addInst(root);
		root.chooseContext();
		root.comp().randomize();
		assertSame(top, root.comp().getReference());
		assertEquals(nextAfter(), next());
	}

	/** The candidates in the order that chooseContext() draws from a fresh generator with the seed. */
	private List<String> expectedOrder(List<String> candidates) {
		List<String> res = new ArrayList<String>(candidates);
		Random r = new Random(SEED);
		for (int i = 0; i + 1 < res.size(); i++)
			Collections.swap(res, i, i + r.nextInt(res.size() - i));
		return res;
	}

	@Test
	void theOrderIsDrawnOnceAtTheTraversal() {
		PSSActionInst sub = traversed("c_c::a");
		sub.chooseContext();
		PSSComponentRefInst comp = sub.comp();
		List<String> candidates = paths(PSSComponentRefInst.collect(top, type("c_c")));
		assertEquals(candidates, paths(comp.candidates()));
		assertEquals(expectedOrder(candidates), paths(comp.order()));
		assertSame(comp.order().get(0), comp.getReference());
		comp.randomize();
		comp.getReference();
		comp.randomize();
		assertSame(comp.order().get(0), comp.getReference());
		assertFalse(comp.isRandomable());
		assertEquals(nextAfter(6, 5, 4, 3, 2), next());
	}

	/** The first draw takes the context from all candidates, as one uniform choice. */
	@Test
	void theContextIsTheFirstDraw() {
		PSSActionInst sub = traversed("c_c::a");
		sub.chooseContext();
		List<String> candidates = paths(PSSComponentRefInst.collect(top, type("c_c")));
		assertEquals(candidates.get(new Random(SEED).nextInt(6)), sub.comp().getReference().componentPath());
	}

	/** Candidates that a constraint on comp alone excludes leave the others in their order. */
	@Test
	void anExclusionLeavesTheOtherCandidatesInTheirOrder() {
		PSSActionInst sub = traversed("c_c::a");
		sub.chooseContext();
		PSSComponentRefInst comp = sub.comp();
		List<PSSComponentInst> order = new ArrayList<PSSComponentInst>(comp.order());
		PSSInst first = order.get(0);
		PSSInst third = order.get(2);
		comp.exclude(c -> c != first && c != third);
		order.remove(first);
		order.remove(third);
		assertEquals(paths(order), paths(comp.order()));
		assertSame(order.get(0), comp.getReference());
		assertEquals(nextAfter(6, 5, 4, 3, 2), next());
	}

	@Test
	void excludingEveryCandidateEndsInOneError() {
		PSSActionInst sub = traversed("c_c::a");
		sub.chooseContext();
		PSSException e = assertThrows(PSSException.class, () -> sub.comp().exclude(c -> false));
		assertEquals("OVERCONSTRAINT", e.getID());
		assertEquals("'" + sub.comp().componentPath() + "' is over-constrained; the candidates are the instances of"
			+ " 'c_c' in the subtree of 'pss_top' (PSS 3.1 Section 11.3.1.1 f)): pss_top.x, pss_top.h.y,"
			+ " pss_top.h.arr[0], pss_top.h.arr[1], pss_top.arr[0], pss_top.arr[1]", e.getMessage());
	}

	/**
	 * A failed solve gives up the context and takes the next candidate of the order, without
	 * a draw; when none is left, one error names the candidates and the last failure.
	 */
	@Test
	void aFailedSolveTakesTheNextCandidateUntilNoneIsLeft() {
		PSSActionInst sub = traversed("c_c::a");
		sub.chooseContext();
		PSSComponentRefInst comp = sub.comp();
		List<PSSComponentInst> order = new ArrayList<PSSComponentInst>(comp.order());
		PSSException empty = (PSSException) PSSException.error("OVERCONSTRAINT", "'v' is over-constrained", 0);
		for (int i = 1; i < order.size(); i++) {
			assertTrue(comp.abandon(empty));
			assertSame(order.get(i), comp.getReference());
		}
		PSSException e = assertThrows(PSSException.class, () -> comp.abandon(empty));
		assertEquals("OVERCONSTRAINT", e.getID());
		assertTrue(e.getMessage().endsWith("; the solve fails with each candidate, last with "
			+ order.get(order.size() - 1).componentPath() + ": 'v' is over-constrained"), e.getMessage());
		assertEquals(nextAfter(6, 5, 4, 3, 2), next());
	}

	/** A failure that proves nothing ends in a randomize fail, not in an over-constraint. */
	@Test
	void aRetryLimitOfTheLastCandidateEndsInARandomizeFail() {
		PSSActionInst sub = traversed("c_c::a");
		sub.chooseContext();
		PSSComponentRefInst comp = sub.comp();
		PSSComponentInst last = comp.order().get(comp.order().size() - 1);
		comp.exclude(c -> c == last);
		PSSException fail = (PSSException) PSSException.create(null, "randomize fail", "randomize fail");
		PSSException e = assertThrows(PSSException.class, () -> comp.abandon(fail));
		assertEquals("RANDOMIZE", e.getID());
		assertTrue(e.getMessage().startsWith("randomize fail: no values found with any candidate of '"), e.getMessage());
		assertTrue(e.getMessage().endsWith(", and the solve fails with each other candidate, last with "
			+ last.componentPath() + ": randomize fail"), e.getMessage());
	}

	@Test
	void oneCandidateHasNothingToGiveUp() {
		PSSActionInst sub = traversed("holder_c::run_a");
		sub.chooseContext();
		assertFalse(sub.comp().abandon((PSSException) PSSException.create(null, "randomize fail", "")));
		assertSame(find(top, "h"), sub.comp().getReference());
		assertEquals(nextAfter(), next());
	}

	/** A domain that the solve gives comp and that excludes the context ends that solve. */
	@Test
	void aDomainWithoutTheContextEndsTheSolve() {
		PSSActionInst sub = traversed("c_c::a");
		sub.chooseContext();
		PSSComponentRefInst comp = sub.comp();
		PSSRefDomain other = new PSSRefDomain();
		for (PSSComponentInst c : comp.candidates()) {
			if (c != comp.getReference())
				other.add(new PSSRefVal(comp.getTypeModel(), c));
		}
		comp.assignDomain(other);
		PSSException e = assertThrows(PSSException.class, comp::randomize);
		assertEquals("OVERCONSTRAINT", e.getID());
		assertTrue(PSSSolver.givesUp(e));
	}

	/** 'comp in [...]' keeps the candidates the list names, in the order of the candidates. */
	@Test
	void inKeepsTheNamedCandidatesInTheirOrder() {
		PSSActionInst sub = traversed("c_c::a");
		sub.chooseContext();
		PSSComponentRefInst comp = sub.comp();
		List<PSSVal> list = List.of(new PSSRefVal(comp.getTypeModel(), find(top, "arr[1]")),
			new PSSRefVal(comp.getTypeModel(), find(top, "b")),
			new PSSRefVal(comp.getTypeModel(), find(top, "x")));
		PSSRefDomain in = comp.getInitDomain().reduceDomainIn(list);
		assertEquals("{ pss_top.x, pss_top.arr[1] }", in.getText());
		assertTrue(comp.getInitDomain().reduceDomainIn(List.of()).isEmpty());
		assertEquals(nextAfter(6, 5, 4, 3, 2), next());
	}

	/** An action that has neither a container nor an inferring action has no context. */
	@Test
	void anActionOutsideTheTreeHasNoContext() {
		PSSActionInst lone = ((PSSActionModel) model.findObject("c_c::a")).declInst(true);
		lone.setRun(run);
		lone.chooseContext();
		lone.comp().randomize();
		assertNull(lone.comp().getReference());
		assertEquals(List.of(), lone.comp().candidates());
		assertTrue(lone.comp().getInitDomain().isEmpty());
		assertEquals(nextAfter(), next());
	}
}
