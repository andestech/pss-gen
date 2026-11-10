package pssgen.inst;

import static org.junit.jupiter.api.Assertions.*;

import java.util.EnumSet;

import org.junit.jupiter.api.Test;

import pssgen.inst.PSSScope.Context;
import pssgen.inst.PSSScope.Step;

/** The lookup policy: which steps of the name lookup apply in which context. */
class PSSScopeTest {

	/**
	 * PSS 2.0 Section 21.3 b): a name in the definition of a type does not reach the
	 * action that traverses it (#49); only an in-line constraint and the tool's own
	 * lookups of iterators and flow objects go on to the traversing action.
	 */
	@Test
	void onlyInlineConstraintsIteratorsAndFlowRefsReachTheTraversingAction() {
		EnumSet<Context> reach = EnumSet.of(Context.ITERATOR, Context.FLOW_REF);
		for (Context c : Context.values()) {
			if (c == Context.LOCAL_REDECLARATION || c == Context.INLINE_CONSTRAINT)
				continue;
			EnumSet<Step> expected = EnumSet.complementOf(EnumSet.of(Step.STOP_AT_LOCAL_SCOPE, Step.THIS_TRAVERSING_ACTION));
			if (!reach.contains(c))
				expected.remove(Step.TRAVERSING_ACTION);
			assertEquals(expected, PSSScope.policy(c), c.name());
		}
	}

	/** An action instance with a child named field, under parent. */
	private static PSSActionInst action(PSSInst parent, String id, String field) {
		PSSActionInst a = new PSSActionInst(id, id, null);
		if (parent != null)
			parent.addInst(a);
		if (field != null)
			a.addInst(new PSSInst(field, "", false));
		return a;
	}

	/** PSS 2.0 Section 17.1.3: an in-line constraint sees the containing action, and no action above it. */
	@Test
	void inlineConstraintGoesUpOneTraversal() {
		PSSActionInst root = action(null, "root_a", "r");
		PSSActionInst mid = action(root, "mid_a", "m");
		PSSActionInst leaf = action(mid, "leaf_a", null);
		assertSame(mid.findChild("m"), PSSScope.resolve(leaf, "m", Context.INLINE_CONSTRAINT));
		assertNull(PSSScope.resolve(leaf, "r", Context.INLINE_CONSTRAINT));
		assertNull(PSSScope.resolve(leaf, "m", Context.MEMBER_CONSTRAINT));
	}

	/** A name a traversing action declares is explained, any number of traversals up; any other is not. */
	@Test
	void hiddenNamesAreExplained() {
		PSSActionInst root = action(null, "root_a", "r");
		PSSActionInst mid = action(root, "mid_a", "m");
		PSSActionInst leaf = action(mid, "leaf_a", null);
		assertTrue(PSSScope.hiddenByTraversal(leaf, "r", Context.EXEC_BLOCK).startsWith(
			"'r' is a field of the traversing action 'root_a' and is not visible in 'leaf_a';"));
		assertTrue(PSSScope.hiddenByTraversal(leaf, "r", Context.INLINE_CONSTRAINT).startsWith(
			"'r' is a field of the traversing action 'root_a' and is not visible in an in-line constraint in 'mid_a',"));
		assertNull(PSSScope.hiddenByTraversal(leaf, "m", Context.INLINE_CONSTRAINT));
		assertNull(PSSScope.hiddenByTraversal(leaf, "x", Context.EXEC_BLOCK));
		assertNull(PSSScope.hiddenByTraversal(root, "r", Context.EXEC_BLOCK));
	}

	/** PSS 2.0 Section 17.1.3: only an in-line constraint reaches the containing action with this. */
	@Test
	void onlyAnInlineConstraintTakesThisToTheTraversingAction() {
		assertEquals(EnumSet.complementOf(EnumSet.of(Step.STOP_AT_LOCAL_SCOPE)), PSSScope.policy(Context.INLINE_CONSTRAINT));
	}

	@Test
	void redeclarationCheckStopsAtTheLocalScope() {
		assertEquals(EnumSet.complementOf(EnumSet.of(Step.STATIC_ITEMS, Step.KEYWORD_PSS_TOP, Step.THIS_TRAVERSING_ACTION)),
			PSSScope.policy(Context.LOCAL_REDECLARATION));
	}

	@Test
	void policiesCannotBeChangedByCallers() {
		assertThrows(UnsupportedOperationException.class,
			() -> PSSScope.policy(Context.MEMBER_CONSTRAINT).remove(Step.TRAVERSING_ACTION));
	}

	/** A path names the child of its first token's instance, found from the start's parent. */
	@Test
	void resolvesFirstTokenUpTheTreeAndTheRestDown() {
		PSSInst top = new PSSInst("top", "", false);
		PSSInst a = top.addInst(new PSSInst("a", "", false));
		PSSInst b = a.addInst(new PSSInst("b", "", false));
		PSSInst here = top.addInst(new PSSInst("here", "", false));
		assertSame(b, PSSScope.resolve(here, "a.b", Context.EXEC_BLOCK));
		assertSame(a, here.findInstance("a", Context.EXEC_BLOCK));
		assertNull(PSSScope.resolve(here, "c", Context.EXEC_BLOCK));
	}
}
