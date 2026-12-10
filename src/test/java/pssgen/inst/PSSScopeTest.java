package pssgen.inst;

import static org.junit.jupiter.api.Assertions.*;

import java.util.EnumSet;

import org.junit.jupiter.api.Test;

import pssgen.inst.PSSScope.Context;
import pssgen.inst.PSSScope.Step;

/** The lookup policy: which steps of the name lookup apply in which context. */
class PSSScopeTest {

	/**
	 * PSS 3.1 Section 18.3 b): a name in the definition of a type does not reach the
	 * action that traverses it (#49); only an in-line constraint and the tool's own
	 * lookups of iterators and flow objects go on to the traversing action.
	 */
	@Test
	void onlyInlineConstraintsIteratorsAndFlowRefsReachTheTraversingAction() {
		EnumSet<Context> reach = EnumSet.of(Context.ITERATOR, Context.FLOW_REF);
		for (Context c : Context.values()) {
			if (c == Context.LOCAL_REDECLARATION || PSSScope.seesTraversingAction(c) || c == Context.ACTION_INIT_TARGET)
				continue;
			EnumSet<Step> expected = EnumSet.complementOf(EnumSet.of(Step.STOP_AT_LOCAL_SCOPE, Step.THIS_TRAVERSING_ACTION,
				Step.HOLDING_INSTANCE));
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

	/** PSS 3.1 Section 13.1.4: an in-line constraint sees the containing action, and no action above it. */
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

	/** PSS 3.1 Section 13.1.4: only an in-line constraint reaches the containing action with this. */
	@Test
	void onlyAnInlineConstraintTakesThisToTheTraversingAction() {
		assertEquals(EnumSet.complementOf(EnumSet.of(Step.STOP_AT_LOCAL_SCOPE, Step.HOLDING_INSTANCE)),
			PSSScope.policy(Context.INLINE_CONSTRAINT));
	}

	/**
	 * PSS 3.1 Section 11.3.1.1 d): the right side of an action initializer resolves as an
	 * in-line constraint does; Section 11.3.1.2 d): its left side names a field of the
	 * traversed action only.
	 */
	@Test
	void actionInitializerResolvesAsAnInlineConstraintAndItsTargetInTheTraversedAction() {
		assertEquals(PSSScope.policy(Context.INLINE_CONSTRAINT), PSSScope.policy(Context.ACTION_INITIALIZER));
		assertEquals(EnumSet.of(Step.ENCLOSING_SCOPES, Step.REST_OF_PATH), PSSScope.policy(Context.ACTION_INIT_TARGET));
		PSSActionInst root = action(null, "root_a", "r");
		PSSActionInst mid = action(root, "mid_a", "m");
		PSSActionInst leaf = action(mid, "leaf_a", "f");
		assertSame(leaf.findChild("f"), PSSScope.resolve(leaf, "f", Context.ACTION_INIT_TARGET));
		assertNull(PSSScope.resolve(leaf, "m", Context.ACTION_INIT_TARGET));
		assertNull(PSSScope.resolve(leaf, "this", Context.ACTION_INIT_TARGET));
		assertSame(leaf.findChild("f"), PSSScope.resolve(leaf, "f", Context.ACTION_INITIALIZER));
		assertSame(mid.findChild("m"), PSSScope.resolve(leaf, "m", Context.ACTION_INITIALIZER));
		assertNull(PSSScope.resolve(leaf, "r", Context.ACTION_INITIALIZER));
		assertSame(mid, PSSScope.resolve(leaf, "this", Context.ACTION_INITIALIZER));
		assertNull(PSSScope.hiddenByTraversal(leaf, "m", Context.ACTION_INIT_TARGET));
		assertTrue(PSSScope.hiddenByTraversal(leaf, "r", Context.ACTION_INITIALIZER).startsWith(
			"'r' is a field of the traversing action 'root_a' and is not visible in 'mid_a';"));
	}

	@Test
	void redeclarationCheckStopsAtTheLocalScope() {
		assertEquals(EnumSet.complementOf(EnumSet.of(Step.STATIC_ITEMS, Step.KEYWORD_PSS_TOP, Step.THIS_TRAVERSING_ACTION,
			Step.HOLDING_INSTANCE)),
			PSSScope.policy(Context.LOCAL_REDECLARATION));
	}

	@Test
	void policiesCannotBeChangedByCallers() {
		assertThrows(UnsupportedOperationException.class,
			() -> PSSScope.policy(Context.MEMBER_CONSTRAINT).remove(Step.TRAVERSING_ACTION));
	}

	/**
	 * The absolute paths pss_top.<field>, pss_top.<sub>.<field>, pss_top.root_a.<field>
	 * and pss_top.root_a.<handle>.<field> (a PSSGen extension, docs/SUPPORT.md) name
	 * the same instance from an action deep in the tree in every context that looks up
	 * pss_top.
	 */
	@Test
	void absolutePathsFromPssTopResolveInEveryContext() {
		PSSComponentInst top = new PSSComponentInst("pss_top", "pss_top", null);
		PSSInst x = top.addInst(new PSSInst("x", "", false));
		PSSInst sub = top.addInst(new PSSComponentInst("sub", "sub_c", null));
		PSSInst k = sub.addInst(new PSSInst("k", "", false));
		PSSActionInst root = action(top, "root_a", "y");
		PSSActionInst h = action(root, "h", "z");
		PSSActionInst leaf = action(h, "leaf_a", null);
		for (Context c : Context.values()) {
			if (!PSSScope.policy(c).contains(Step.KEYWORD_PSS_TOP))
				continue;
			assertSame(x, PSSScope.resolve(leaf, "pss_top.x", c), c.name());
			assertSame(k, PSSScope.resolve(leaf, "pss_top.sub.k", c), c.name());
			assertSame(root.findChild("y"), PSSScope.resolve(leaf, "pss_top.root_a.y", c), c.name());
			assertSame(h.findChild("z"), PSSScope.resolve(leaf, "pss_top.root_a.h.z", c), c.name());
			assertNull(PSSScope.resolve(leaf, "pss_top.nope", c), c.name());
		}
	}

	/**
	 * A package function invocation has no parent (PSS 3.1 Section 18.3 c)); pss_top is
	 * found through its owner, the instance that calls it.
	 */
	@Test
	void pssTopIsFoundFromAPackageFunctionThroughItsCaller() {
		PSSComponentInst top = new PSSComponentInst("pss_top", "pss_top", null);
		PSSInst x = top.addInst(new PSSInst("x", "", false));
		PSSActionInst root = action(top, "root_a", "y");
		PSSInst call = new PSSInst("f", "", false);
		call.setOwner(root);
		assertSame(x, PSSScope.resolve(call, "pss_top.x", Context.FUNCTION_BODY));
		assertSame(root.findChild("y"), PSSScope.resolve(call, "pss_top.root_a.y", Context.FUNCTION_BODY));
		assertNull(PSSScope.resolve(call, "x", Context.FUNCTION_BODY));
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
