package pssgen.expr;

import static org.junit.jupiter.api.Assertions.*;

import java.io.PrintWriter;
import java.io.StringWriter;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.spi.ToolProvider;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;

/**
 * The typed evaluation of PSS 3.1 Section 8.7 does not reach constraints: the solver, the
 * linear forms and the path reads it uses, every deduceDomain method, and the eval method
 * of each operator, relational, 'in', range, cast, value list and map node refer to no
 * typed method or type (evalAt, selfType, declaredType, PSSTyped, PSSTypedArith,
 * PSSExprType, PSSDeclaredTypes). The bytecode is read with javap -c -p, so a reference
 * made through a helper of the same class is found too. The path nodes, whose eval a
 * typed leaf calls, are not on the list.
 * <p>
 * Each scan reads the comments javap writes on the instructions of the methods it reads:
 * <ul>
 * <li>the solver side (the classes of pssgen.solver with their nested classes, and the
 * classes of GUARDED_CLASSES without theirs): every method of each class, the bodies
 * of its lambdas included, which javap -p lists as methods of the class;</li>
 * <li>the nodes of GUARDED_NODES: eval, the methods whose name starts with lambda$eval$,
 * and the methods of the same class that these call, at any depth;</li>
 * <li>every class of the main code that has a deduceDomain method: deduceDomain and the
 * methods of the same class that it calls, at any depth; no lambda body.</li>
 * </ul>
 * The node and deduceDomain scans follow a call only to a method of the same class, from
 * an invoke instruction: a method that an invokedynamic instruction names only in its
 * bootstrap arguments (a method reference or the body of a lambda) is not followed, and
 * a method of another class is not read.
 */
class TypedBoundaryTest {

	/**
	 * A reference to the typed evaluation in a javap comment: a member, a class or a
	 * descriptor.
	 */
	private static final Pattern TYPED = Pattern.compile(
		"PSSTyped[.;$:]|PSSTypedArith|PSSExprType|PSSDeclaredTypes|[. ](?:evalAt|selfType|declaredType):");

	/** A class header of javap -p output. */
	private static final Pattern CLASS = Pattern.compile("^(?:[a-z]+ )*(?:class|interface|enum) ([\\w.$]+)");

	/** A method header: two spaces, modifiers and a name followed by its parameters. */
	private static final Pattern METHOD = Pattern.compile("^  [^ ].*?([\\w$<>]+)\\(.*\\)[^;]*;$");

	/**
	 * A call of a method of the given class in a javap comment, which names no class for
	 * its own.
	 */
	private static Pattern ownCall(String cls) {
		return Pattern.compile("Method (?:" + Pattern.quote(cls.replace('.', '/')) + "\\.)?\"?([\\w$<>]+)\"?:");
	}

	/** The node classes whose eval is guarded. */
	private static final List<String> GUARDED_NODES = List.of("PSSExpression", "PSSAddExpression", "PSSSubExpression",
		"PSSMulExpression", "PSSDivExpression", "PSSModExpression", "PSSBitwiseAndExpression", "PSSBitwiseOrExpression",
		"PSSBitwiseXorExpression", "PSSBitwiseNotExpression", "PSSLeftShiftExpression", "PSSRightShiftExpression",
		"PSSUnaryMinusExpression", "PSSBinaryExpression", "PSSLogicalAndExpression", "PSSLogicalOrExpression",
		"PSSLogicalNotExpression", "PSSLessThanExpression", "PSSLessEqualExpression", "PSSGreaterThanExpression",
		"PSSGreaterEqualExpression", "PSSEqualExpression", "PSSNotEqualExpression", "PSSInExpression",
		"PSSOpenRangeListExpression", "PSSOpenRangeValueExpression", "PSSCastExpression", "PSSAggregateExpression",
		"PSSMapExpression");

	/**
	 * The node classes whose eval is not guarded: the leaves, whose value a typed leaf
	 * converts, and the path nodes, exempt by name.
	 */
	private static final List<String> UNGUARDED_NODES = List.of("PSSPrimaryExpression", "PSSRefPathExpression",
		"PSSMemberPathElemExpression", "PSSFunctionCallExpression");

	/** The classes of the solver side whose every method is guarded, besides pssgen.solver. */
	private static final List<String> GUARDED_CLASSES = List.of("pssgen.expr.PSSLinear", "pssgen.expr.PSSPathReads",
		"pssgen.expr.PSSRelation");

	private static Path classes() throws Exception {
		return Paths.get(PSSExpression.class.getProtectionDomain().getCodeSource().getLocation().toURI());
	}

	/** The names of the classes in a package directory, with their nested classes. */
	private static List<String> classesIn(String pkg) throws Exception {
		Path dir = classes().resolve(pkg.replace('.', '/'));
		try (Stream<Path> s = Files.list(dir)) {
			return s.map(p -> p.getFileName().toString()).filter(n -> n.endsWith(".class")).sorted()
				.map(n -> pkg + "." + n.substring(0, n.length() - ".class".length())).collect(Collectors.toList());
		}
	}

	/** Every class of the main code. */
	private static List<String> allClasses() throws Exception {
		Path root = classes();
		try (Stream<Path> s = Files.walk(root)) {
			return s.filter(p -> p.toString().endsWith(".class")).map(p -> root.relativize(p).toString())
				.map(n -> n.substring(0, n.length() - ".class".length()).replace('/', '.')).sorted()
				.collect(Collectors.toList());
		}
	}

	/**
	 * The javap -c -p text of each class, per class and method: the instruction lines of
	 * each method.
	 */
	private static Map<String, Map<String, List<String>>> disassemble(List<String> names) throws Exception {
		ToolProvider javap = ToolProvider.findFirst("javap").orElseThrow();
		Map<String, Map<String, List<String>>> res = new LinkedHashMap<String, Map<String, List<String>>>();
		for (int from = 0; from < names.size(); from += 50) {
			List<String> args = new ArrayList<String>(List.of("-c", "-p", "-classpath", classes().toString()));
			args.addAll(names.subList(from, Math.min(names.size(), from + 50)));
			StringWriter out = new StringWriter();
			StringWriter err = new StringWriter();
			int rc = javap.run(new PrintWriter(out), new PrintWriter(err), args.toArray(new String[0]));
			assertEquals(0, rc, err.toString());
			String cls = null;
			List<String> method = null;
			for (String line : out.toString().split("\n")) {
				Matcher c = CLASS.matcher(line);
				if (c.find()) {
					cls = c.group(1);
					res.put(cls, new LinkedHashMap<String, List<String>>());
					method = null;
					continue;
				}
				Matcher m = METHOD.matcher(line);
				if (cls != null && (m.matches() || line.equals("  static {};"))) {
					String name = m.matches() ? m.group(1) : "<clinit>";
					method = res.get(cls).computeIfAbsent(name, k -> new ArrayList<String>());
					continue;
				}
				if (method != null && line.contains("//"))
					method.add(line.trim());
			}
		}
		return res;
	}

	/**
	 * The scan of a guarded class found its methods: one at least, and one at least with
	 * instruction comments, so that a change of the javap format does not leave the scan
	 * empty.
	 */
	private static void assertScanned(String cls, Map<String, List<String>> methods) {
		assertFalse(methods.isEmpty(), cls + ": no method found");
		assertTrue(methods.values().stream().anyMatch(lines -> !lines.isEmpty()), cls + ": no instruction comment found");
	}

	/** The lines of methods of cls that refer to the typed evaluation, with the methods named. */
	private static List<String> typedIn(String cls, Map<String, List<String>> methods, Set<String> names) {
		List<String> hits = new ArrayList<String>();
		for (String name : names) {
			for (String line : methods.getOrDefault(name, List.of())) {
				if (TYPED.matcher(line).find())
					hits.add(cls + "." + name + ": " + line);
			}
		}
		return hits;
	}

	/** The methods named start, and the methods of the same class they call, at any depth. */
	private static Set<String> reached(String cls, Map<String, List<String>> methods, Set<String> start) {
		Set<String> res = new LinkedHashSet<String>();
		List<String> todo = new ArrayList<String>(start);
		Pattern own = ownCall(cls);
		while (!todo.isEmpty()) {
			String name = todo.remove(todo.size() - 1);
			if (!res.add(name))
				continue;
			for (String line : methods.getOrDefault(name, List.of())) {
				Matcher m = own.matcher(line);
				if (m.find())
					todo.add(m.group(1));
			}
		}
		return res;
	}

	@Test
	void theSolverSideRefersToNoTypedEvaluation() throws Exception {
		List<String> names = new ArrayList<String>(classesIn("pssgen.solver"));
		assertTrue(names.size() > 20, names.toString());
		names.addAll(GUARDED_CLASSES);
		Map<String, Map<String, List<String>>> code = disassemble(names);
		assertEquals(names.size(), code.size(), code.keySet().toString());
		List<String> hits = new ArrayList<String>();
		for (Map.Entry<String, Map<String, List<String>>> e : code.entrySet()) {
			assertScanned(e.getKey(), e.getValue());
			hits.addAll(typedIn(e.getKey(), e.getValue(), e.getValue().keySet()));
		}
		assertEquals(List.of(), hits);
	}

	@Test
	void noDeduceDomainRefersToTypedEvaluation() throws Exception {
		Map<String, Map<String, List<String>>> code = disassemble(allClasses());
		List<String> hits = new ArrayList<String>();
		Set<String> with = new TreeSet<String>();
		for (Map.Entry<String, Map<String, List<String>>> e : code.entrySet()) {
			if (!e.getValue().containsKey("deduceDomain"))
				continue;
			with.add(e.getKey());
			assertScanned(e.getKey(), e.getValue());
			hits.addAll(typedIn(e.getKey(), e.getValue(), reached(e.getKey(), e.getValue(), Set.of("deduceDomain"))));
		}
		assertTrue(with.size() >= 15, with.toString());
		assertEquals(List.of(), hits);
	}

	@Test
	void noNodeEvalRefersToTypedEvaluation() throws Exception {
		List<String> names = GUARDED_NODES.stream().map(n -> "pssgen.expr." + n).collect(Collectors.toList());
		Map<String, Map<String, List<String>>> code = disassemble(names);
		List<String> hits = new ArrayList<String>();
		for (String cls : names) {
			Map<String, List<String>> methods = code.get(cls);
			assertNotNull(methods, cls);
			assertScanned(cls, methods);
			// '**' has no eval of its own: it is PSSExpression.eval, which is on the list
			if (!cls.equals("pssgen.expr.PSSBinaryExpression"))
				assertTrue(methods.containsKey("eval"), cls);
			Set<String> start = new LinkedHashSet<String>();
			for (String m : methods.keySet()) {
				if (m.equals("eval") || m.startsWith("lambda$eval$"))
					start.add(m);
			}
			hits.addAll(typedIn(cls, methods, reached(cls, methods, start)));
		}
		assertEquals(List.of(), hits);
	}

	/** Every expression node is on one list or the other, so a new node is classified. */
	@Test
	void everyNodeIsClassified() throws Exception {
		Set<String> nodes = new TreeSet<String>();
		for (String cls : classesIn("pssgen.expr")) {
			String simple = cls.substring("pssgen.expr.".length());
			if (simple.endsWith("Expression"))
				nodes.add(simple);
		}
		Set<String> listed = new TreeSet<String>(GUARDED_NODES);
		listed.addAll(UNGUARDED_NODES);
		assertEquals(listed, nodes);
	}

	/**
	 * The scan finds a reference where there is one: in evalAt, in a helper evalAt calls,
	 * to PSSDeclaredTypes and to a declaredType method.
	 */
	@Test
	void theScanFindsATypedReference() throws Exception {
		Map<String, Map<String, List<String>>> code = disassemble(List.of("pssgen.expr.PSSAddExpression",
			"pssgen.expr.PSSEqualExpression", "pssgen.expr.PSSTyped"));
		Map<String, List<String>> add = code.get("pssgen.expr.PSSAddExpression");
		assertFalse(typedIn("PSSAddExpression", add, Set.of("evalAt")).isEmpty());
		assertFalse(typedIn("PSSAddExpression", add, Set.of("selfType")).isEmpty());
		assertEquals(List.of(), typedIn("PSSAddExpression", add, Set.of("eval")));
		Map<String, List<String>> eq = code.get("pssgen.expr.PSSEqualExpression");
		Set<String> fromEvalAt = reached("pssgen.expr.PSSEqualExpression", eq, Set.of("evalAt"));
		assertTrue(fromEvalAt.contains("equalityAt"), fromEvalAt.toString());
		assertFalse(typedIn("PSSEqualExpression", eq, Set.of("equalityAt")).isEmpty());
		assertFalse(typedIn("PSSTyped", code.get("pssgen.expr.PSSTyped"), Set.of("value")).isEmpty());
		Map<String, Map<String, List<String>>> path = disassemble(List.of("pssgen.expr.PSSMemberPathElemExpression",
			"pssgen.expr.PSSFunctionCallExpression"));
		Map<String, List<String>> elem = path.get("pssgen.expr.PSSMemberPathElemExpression");
		assertFalse(typedIn("PSSMemberPathElemExpression", elem, Set.of("declaredPath")).isEmpty(), "PSSDeclaredTypes");
		Map<String, List<String>> call = path.get("pssgen.expr.PSSFunctionCallExpression");
		assertFalse(typedIn("PSSFunctionCallExpression", call, Set.of("declaredType")).isEmpty(), "declaredType");
	}
}
