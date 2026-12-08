package pssgen.inst;

import static org.junit.jupiter.api.Assertions.*;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import pssgen.cli.PSSGenMain;

/**
 * What a name means where it is used: one input per way the name lookup can go
 * (PSSInst.findInstance, findInstanceUnder, findStaticInst, findChild). Each test
 * records what PSSGen does today; a test named knownBug... records a result that
 * the LRM does not allow, and names the issue.
 */
class NameResolutionTest {

	@TempDir
	Path tmp;

	/** exit status, stdout without the elapsed-time prefix, and test.s (null if not written) */
	private String[] run(String name) throws Exception {
		return run(name, "pss_top::root_a");
	}

	private String[] run(String name, String root) throws Exception {
		Path in = tmp.resolve("test.pss");
		try (InputStream s = getClass().getResourceAsStream("name_resolution/" + name + ".pss")) {
			assertNotNull(s, name);
			Files.copy(s, in, StandardCopyOption.REPLACE_EXISTING);
		}
		Path out = tmp.resolve("test.s");
		Files.deleteIfExists(out);
		String[] args = { "-seed", "1", in.toString(), "-o", out.toString(), "-root", root };
		ByteArrayOutputStream bo = new ByteArrayOutputStream();
		int status;
		try (PrintStream o = new PrintStream(bo, true, "UTF-8")) {
			status = PSSGenMain.run(args, o, o);
		}
		String text = bo.toString("UTF-8").replaceAll("(?m)^\\[\\d+\\.\\d{3}s\\] ", "");
		String testS = Files.exists(out) ? new String(Files.readAllBytes(out), StandardCharsets.UTF_8) : null;
		return new String[] { String.valueOf(status), text, testS };
	}

	/** The input generates test.s with exactly these lines. */
	private void assertGenerates(String name, String... lines) throws Exception {
		String[] r = run(name);
		assertEquals("0", r[0], r[1]);
		assertEquals(String.join("\n", lines) + "\n", r[2], r[1]);
	}

	/**
	 * The input fails with exit status 1 and this last line on stdout, which starts with
	 * the location line:col of the input after its tag.
	 */
	private void assertFailsAt(String name, int line, int col, String lastLine) throws Exception {
		assertFails(name, StatementLocation.at(lastLine, tmp.resolve("test.pss"), line, col));
	}

	/** The input fails with exit status 1 and this last line on stdout. */
	private void assertFails(String name, String lastLine) throws Exception {
		String[] r = run(name);
		assertEquals("1", r[0], r[1]);
		String[] out = r[1].split("\n");
		assertEquals(lastLine, out[out.length - 1], r[1]);
	}

	// --- a field of the action itself

	@Test
	void ownFieldFromMemberConstraintExecBlockAndTemplate() throws Exception {
		assertGenerates("own_field", "x=4 y=5");
	}

	@Test
	void subActionFieldShadowsTraversingActionField() throws Exception {
		assertGenerates("shadowed_by_sub_action", "v=1 w=1");
	}

	// --- a name of the traversing action (#49)

	/** "... is not visible in 'user'; ..." for a field of the traversing action 'owner'. */
	private static String hiddenField(String id, String owner, String user) {
		return "PSS-ERROR: [PSS 3.1 Section 18.3] '" + id + "' is a field of the traversing action '" + owner
			+ "' and is not visible in '" + user + "'; " + passHint(user);
	}

	private static String passHint(String user) {
		return "pass the value to '" + user + "' with an in-line constraint on its traversal (PSS 3.1 Section 13.1.4)";
	}

	/** #49, PSS 3.1 18.3 b): a member constraint's names resolve in its own type, not in the traversing action. */
	@Test
	void memberConstraintDoesNotSeeTraversingActionField() throws Exception {
		assertFails("traversing_member_constraint", hiddenField("root_val", "root_a", "sub_a"));
	}

	/** #49: two traversals down, the root action's field is not found either. */
	@Test
	void memberConstraintDoesNotSeeFieldTwoTraversalsUp() throws Exception {
		assertFails("traversing_two_levels", hiddenField("root_val", "root_a", "leaf_a"));
	}

	/** The exec block analog of #49. */
	@Test
	void execBlockDoesNotSeeTraversingActionField() throws Exception {
		assertFailsAt("traversing_exec_block", 12, 12, hiddenField("root_val", "root_a", "sub_a"));
	}

	/** An exec block does not assign a field of the traversing action either. */
	@Test
	void execBlockDoesNotAssignTraversingActionField() throws Exception {
		assertFailsAt("traversing_exec_write", 13, 12, hiddenField("count", "root_a", "sub_a"));
	}

	/** The target template analog of #49. */
	@Test
	void templateDoesNotSeeTraversingActionField() throws Exception {
		assertFails("traversing_template", hiddenField("root_val", "root_a", "sub_a"));
	}

	/** The activity analog of #49: the count of a repeat. */
	@Test
	void activityDoesNotSeeTraversingActionField() throws Exception {
		assertFails("traversing_activity", hiddenField("n", "root_a", "mid_a"));
	}

	/** The activity analog of #49: the collection of a foreach. */
	@Test
	void activityForeachDoesNotSeeTraversingActionField() throws Exception {
		assertFails("traversing_activity_foreach", hiddenField("vals", "root_a", "mid_a"));
	}

	/** An activity does not traverse a handle of the traversing action. */
	@Test
	void activityDoesNotTraverseTraversingActionHandle() throws Exception {
		assertFails("traversing_handle", "PSS-ERROR: [PSS 3.1 Section 18.3] 'h' is an action handle of the traversing action"
			+ " 'root_a' and is not visible in 'mid_a'; traverse it in the activity of 'root_a'");
	}

	/** The field initializer analog of #49. */
	@Test
	void fieldInitializerDoesNotSeeTraversingActionField() throws Exception {
		assertFailsAt("traversing_declaration", 10, 15, hiddenField("root_val", "root_a", "sub_a"));
	}

	/** The array size analog of #49. */
	@Test
	void arraySizeDoesNotSeeTraversingActionField() throws Exception {
		assertFailsAt("traversing_array_size", 10, 12, hiddenField("n", "root_a", "sub_a"));
	}

	/**
	 * A struct field of a traversed action does not see the traversing action either: a
	 * name in a struct type resolves in the type (PSS 3.1 Section 18.3 b)).
	 */
	@Test
	void structInTraversedActionDoesNotSeeTraversingActionField() throws Exception {
		assertFailsAt("traversing_struct", 5, 26, "PSS-ERROR: [PSSMemberPathElemExpression] root_val is not defined.");
	}

	/** A repeat index of the traversing action's activity is no field; the message says what it is. */
	@Test
	void templateDoesNotSeeTraversingActionRepeatIndex() throws Exception {
		assertFails("traversing_repeat_index", "PSS-ERROR: [PSS 3.1 Section 18.3] 'i' is a repeat index in the activity of"
			+ " the traversing action 'root_a' and is not visible in 'sub_a'; " + passHint("sub_a"));
	}

	@Test
	void memberConstraintDoesNotSeeTraversingActionForeachIterator() throws Exception {
		assertFails("traversing_foreach_iterator", "PSS-ERROR: [PSS 3.1 Section 18.3] 'v' is a foreach iterator or index"
			+ " in the activity of the traversing action 'root_a' and is not visible in 'sub_a'; " + passHint("sub_a"));
	}

	/** A function body sees no action field, whoever calls it. */
	@Test
	void functionBodyDoesNotSeeTheCallersTraversingAction() throws Exception {
		assertFailsAt("traversing_function_body", 4, 15, "PSS-ERROR: [PSSMemberPathElemExpression] root_val is not defined.");
	}

	/** PSS 3.1 18.3 b) 5): a static const of the component, not the traversing action's field of that name. */
	@Test
	void staticConstIsNotHiddenByTraversingActionField() throws Exception {
		assertGenerates("static_const_not_hidden_by_traversing_action", "val=5");
	}

	/** PSS 3.1 18.3 b) 5): an enum item of the component, not the traversing action's field of that name. */
	@Test
	void enumItemIsNotHiddenByTraversingActionField() throws Exception {
		assertGenerates("enum_item_not_hidden_by_traversing_action", "slow=SLOW fast=FAST");
	}

	/** PSS 3.1 13.1.4: an in-line constraint may name fields of the containing action. */
	@Test
	void inlineConstraintSeesTraversingActionField() throws Exception {
		assertGenerates("traversing_inline_constraint", "val=9");
	}

	/** PSS 3.1 13.1.4: only the containing action, not the action that traverses it in turn. */
	@Test
	void inlineConstraintDoesNotSeeFieldTwoTraversalsUp() throws Exception {
		assertFails("traversing_inline_two_levels", "PSS-ERROR: [PSS 3.1 Section 18.3] 'root_val' is a field of the"
			+ " traversing action 'root_a' and is not visible in an in-line constraint in 'mid_a', which sees the fields"
			+ " of 'mid_a' and of the traversed action; declare a rand field in 'mid_a' and set it with an in-line"
			+ " constraint on the traversal of 'mid_a' (PSS 3.1 Section 13.1.4)");
	}

	/** PSS 3.1 13.1.4: a handle, this.field, a struct path and activity names of the containing action. */
	@Test
	void inlineConstraintSeesNamesOfTheContainingAction() throws Exception {
		String[] r = run("inline_containing_action_names");
		assertEquals("0", r[0], r[1]);
		String[] lines = r[2].split("\n");
		assertEquals(7, lines.length, r[2]);
		int[] v = new int[lines.length];
		for (int i = 0; i < lines.length; i++) {
			assertTrue(lines[i].startsWith("val="), r[2]);
			v[i] = Integer.parseInt(lines[i].substring(4));
		}
		assertEquals(v[0] + 1, v[1], r[2]);		// s1.val
		assertTrue(v[2] >= 4 && v[2] <= 6, r[2]);	// this.root_val
		assertTrue(v[3] >= 1 && v[3] <= 15, r[2]);	// cfg.hi, above cfg.lo
		assertEquals(v[2], v[4], r[2]);			// root_val under the if
		assertEquals(0, v[5], r[2]);			// the repeat index
		assertEquals(1, v[6], r[2]);
	}

	/** An inferred action is no traversal of root_a's activity, so it sees no field of root_a either. */
	@Test
	void inferredActionDoesNotSeeRootActionField() throws Exception {
		assertFailsAt("flow_inferred_action", 9, 32, "PSS-ERROR: [PSSMemberPathElemExpression] root_val is not defined.");
	}

	/** The migration of #49 with flow objects: an in-line constraint passes the value to the producer. */
	@Test
	void inlineConstraintPassesValueToBoundProducer() throws Exception {
		assertGenerates("flow_bind_inline", "prod d=7", "cons d=7");
	}

	/** PSS 3.1 13.1.4: the containing action may itself be traversed. */
	@Test
	void inlineConstraintSeesActivityVariablesOfATraversedContainingAction() throws Exception {
		assertGenerates("inline_activity_variables", "val=3", "val=3", "val=4", "val=5", "val=6");
	}

	// --- this, comp, pss_top

	@Test
	void thisIsTheTraversingActionOrTheRootAction() throws Exception {
		assertGenerates("this_keyword", "root this.v=9", "sub v=1 w=9");
	}

	@Test
	void thisOutsideAnActionIsAnError() throws Exception {
		assertFailsAt("this_outside_action", 5, 8, "PSS-ERROR: [] The reference \"this\" should be used in an action.");
	}

	@Test
	void compIsTheComponentOfTheAction() throws Exception {
		assertGenerates("comp_keyword", "x=6 cv=6");
	}

	@Test
	void compOutsideAnActionIsAnError() throws Exception {
		assertFailsAt("comp_outside_action", 5, 8, "PSS-ERROR: [] The reference \"comp\" should be used in an action.");
	}

	@Test
	void pssTopIsTheTopComponent() throws Exception {
		assertGenerates("pss_top_keyword", "x=11 tv=11");
	}

	/**
	 * An action does not see its component's fields without comp., this. or pss_top.
	 * (PSS 3.1 Section 9.1.4.1 e)).
	 */
	@Test
	void componentFieldWithoutCompIsNotFound() throws Exception {
		assertFails("component_field_unqualified", "PSS-ERROR: [PSS 3.1 Section 9.1.4.1 e)] " + tmp.resolve("test.pss")
				+ ":6:24: 'cv' is a field of component 'pss_top'; an action shall access it as 'comp.cv'");
	}

	// --- paths, enum items, package statics

	@Test
	void restOfPathGoesDownTheInstanceTree() throws Exception {
		assertGenerates("multi_token_path", "b=13");
	}

	@Test
	void enumItemsUnqualifiedAndQualifiedWithTheType() throws Exception {
		assertGenerates("enum_items", "c=GREEN d=BLUE");
	}

	@Test
	void enumItemsOfTheEnclosingPackage() throws Exception {
		String[] r = run("package_statics", "p::pss_top::root_a");
		assertEquals("0", r[0], r[1]);
		assertEquals("m=M1 n=M0\n", r[2], r[1]);
	}

	/** PSS 3.1 18.1.3: pkg::type::item from a component outside the package. */
	@Test
	void enumItemQualifiedWithAnotherPackage() throws Exception {
		assertGenerates("package_statics_qualified", "m=M1");
	}

	/** PSS 3.1 18.1.3, 18.3 a): an item of an enum of a wildcard-imported package, unqualified. */
	@Test
	void enumItemOfAWildcardImportedPackage() throws Exception {
		assertGenerates("package_statics_import", "n=M0");
	}

	/** PSS 3.1 18.1.3: "If the same name is declared in two wildcard-imported packages, neither is imported." */
	@Test
	void enumItemOfTwoWildcardImportedPackagesIsNotFound() throws Exception {
		assertFailsAt("package_statics_import_ambiguous", 14, 24, "PSS-ERROR: [PSSMemberPathElemExpression] IDLE is not defined.");
	}

	/** PSS 3.1 18.3 a): an item of the expected type is found before any import is searched. */
	@Test
	void enumItemOfTwoWildcardImportedPackagesThroughTheExpectedType() throws Exception {
		assertGenerates("package_statics_import_ambiguous_expected", "v=IDLE");
	}

	/** PSS 3.1 18.1.3: "import statements are not transitive." */
	@Test
	void enumItemOfAPackageImportedByAnImportedPackageIsNotFound() throws Exception {
		assertFailsAt("package_statics_not_transitive", 13, 24, "PSS-ERROR: [PSSMemberPathElemExpression] B is not defined.");
	}

	// --- components

	@Test
	void nestedComponentInitializerSeesItsOwnFields() throws Exception {
		assertGenerates("component_nested", "b=3");
	}

	/** The lookup jumps from a nested component past the enclosing components. */
	@Test
	void nestedComponentInitializerDoesNotSeeTheEnclosingComponent() throws Exception {
		assertFailsAt("component_nested_outer", 3, 15, "PSS-ERROR: [PSSMemberPathElemExpression] tv is not defined.");
	}

	// --- function bodies, activities, iterators

	@Test
	void functionBodySeesParameterLocalAndComponentField() throws Exception {
		assertGenerates("function_body", "r=8");
	}

	/** PSS 3.1 18.3 c): a bare name in a package function is the package's constant, not the caller's field. */
	@Test
	void packageFunctionSeesItsPackageNotTheCallingComponent() throws Exception {
		assertGenerates("package_function_names", "r=72");
	}

	/** A field of the calling action's component is named by its path from pss_top. */
	@Test
	void packageFunctionDoesNotSeeTheCallingComponentsField() throws Exception {
		assertFailsAt("package_function_component_field", 4, 11, "PSS-ERROR: [PSSMemberPathElemExpression] k is not defined; the"
			+ " component field is 'pss_top.sub.k', which a package function names by that path (PSS 3.1 Section 18.3 c))");
	}

	@Test
	void activitySeesActionFieldAndHandle() throws Exception {
		assertGenerates("activity_names", "val=1", "val=1", "val=2");
	}

	/** PSS 3.1 13.4.8: a handle's fields are read only after the activity traverses it. */
	@Test
	void activityDoesNotReadAHandleBeforeItsTraversal() throws Exception {
		assertFailsAt("handle_not_yet_traversed", 6, 16, "PSS-ERROR: [PSSMemberPathElemExpression] c.y is not defined.");
	}

	@Test
	void foreachSeesItsIteratorAndIndex() throws Exception {
		assertGenerates("foreach_iterators", "sum=8", "val=1", "val=3", "val=5");
	}

	// --- the initializer of a static const (PSS 3.1 8.2, 19.1.2)

	/** PSS 3.1 8.2, 18.3 b), c): a call in the initializer names a function of the scopes around the constant. */
	@Test
	void constInitializerCallsFunctionsOfItsPackagesAndQualified() throws Exception {
		assertGenerates("const_context_function", "pk=8 gk=111");
	}

	@Test
	void constInitializerDoesNotReachPssTop() throws Exception {
		assertFails("const_context_pss_top", "PSS-ERROR: [PSS 3.1 Section 8.2] A constant expression reads only constants,"
			+ " enum items and function arguments: 'K = pss_top.tv+1' reads 'pss_top.tv'");
	}

	@Test
	void constInitializerHasNoComp() throws Exception {
		assertFails("const_context_comp", "PSS-ERROR: [PSS 3.1 Section 8.2] A constant expression reads only constants,"
			+ " enum items and function arguments: 'K = comp.tv' reads 'comp.tv'");
	}

	@Test
	void constInitializerHasNoThis() throws Exception {
		assertFails("const_context_this", "PSS-ERROR: [PSS 3.1 Section 8.2] A constant expression reads only constants,"
			+ " enum items and function arguments: 'K = this.x' reads 'this.x'");
	}

	// --- the redeclaration check of procedural data declarations

	@Test
	void functionLocalMayTakeTheNameOfAComponentField() throws Exception {
		assertGenerates("redeclaration_function", "r=1");
	}

	/** PSS 3.1 20.7.1: an exec block is a nested scope; its local hides the action's field there. */
	@Test
	void execBlockLocalMayTakeTheNameOfAnActionField() throws Exception {
		assertGenerates("redeclaration_exec_block", "x=2");
	}

	/** A local is no member of a namespace (PSS 3.1 18.3), so it may take the name of an enum item. */
	@Test
	void localMayTakeTheNameOfAnEnumItem() throws Exception {
		assertGenerates("redeclaration_enum_item", "r=1");
	}

	@Test
	void twoLocalsOfOneNameAreARedeclaration() throws Exception {
		assertFailsAt("redeclaration_same_scope", 6, 12, "PSS-ERROR: [PSSDataDeclProcStmt] t is redeclared in the same scope.");
	}
}
