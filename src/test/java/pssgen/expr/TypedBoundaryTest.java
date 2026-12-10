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
 * made through a helper of the same class is found too. The two path nodes and the domain
 * bound node are not on the list (see UNGUARDED_NODES); the methods of the path nodes
 * that choose by the context are read by pathsChooseByTheContext.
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

	/** An instruction without a comment that the choosers are read for: a branch or a return. */
	private static final Pattern BRANCH =
		Pattern.compile("^(\\d+): (if\\w*|goto|[ailfd]?return)\\s*(\\d+)?$");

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
		"PSSMapExpression", "PSSPrimaryExpression", "PSSNullExpression", "PSSFunctionCallExpression",
		"PSSConditionalExpression");

	/**
	 * The node classes whose eval is not guarded, each exempt by name for one reason: the
	 * two path nodes evaluate the subscripts, part-select bounds and call arguments in them
	 * by the context of the path (PSSMemberPathElemExpression.inConstraint, m_context): in
	 * a constraint as eval evaluates them, elsewhere by PSS 3.1 Section 8.7. So their eval
	 * refers to PSSTyped, and a constraint does not reach it (see ConstraintSideTest). The
	 * domain bound node evaluates a value or range bound of the domain of an integer type
	 * at its own type, in the constraint that the domain is (PSS 3.1 Section 7.2.1 d)), so
	 * its eval refers to the typed evaluation, and so does the method that gives PSSLinear
	 * the typed constant of a bound (see theBoundNodeIsTyped). The signed number node and
	 * the signed cast node give a negative sized signed number and the negative result of a
	 * cast to a signed type the value that the type of the comparison they are an operand of
	 * converts it to (PSS 3.1 Section 8.7.1), so their eval asks PSSComparisonContext, which
	 * reads the types of the operands of that comparison (see theComparisonNodesReadTypesOnly).
	 * The compared operation node gives the result of an operator on such an operand in the
	 * bits of that type, which it asks PSSComparisonContext for in the same way. The compared
	 * path node gives a path of a signed type the bits of its value under an unsigned
	 * comparison, so its eval reads the type of the path (selfType) and asks
	 * PSSComparisonContext whether the comparison is unsigned.
	 */
	private static final List<String> UNGUARDED_NODES = List.of("PSSRefPathExpression",
		"PSSMemberPathElemExpression", "PSSDomainBoundExpression", "PSSSignedNumberExpression",
		"PSSSignedCastExpression", "PSSComparedOperationExpression", "PSSComparedPathExpression");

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
				boolean kept = line.contains("//") || BRANCH.matcher(line.trim()).matches();
				if (method != null && kept)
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
		return reached(cls, methods, start, Set.of());
	}

	/** As reached, without following the calls that the methods named stop make. */
	private static Set<String> reached(String cls, Map<String, List<String>> methods,
			Set<String> start, Set<String> stop) {
		Set<String> res = new LinkedHashSet<String>();
		List<String> todo = new ArrayList<String>(start);
		Pattern own = ownCall(cls);
		while (!todo.isEmpty()) {
			String name = todo.remove(todo.size() - 1);
			if (!res.add(name) || stop.contains(name))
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
			// '**' and null have no eval of their own: they are PSSExpression.eval and
			// PSSPrimaryExpression.eval, which are on the list
			if (!cls.equals("pssgen.expr.PSSBinaryExpression") && !cls.equals("pssgen.expr.PSSNullExpression"))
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

	/**
	 * The methods of the path nodes through which they reach PSSTyped: each asks
	 * inConstraint first and jumps on false (ifeq) past an arm that calls eval (directly
	 * or in a lambda), refers to no PSSTyped method and returns; PSSTyped is referred to
	 * after the jump target only. So a constraint takes the eval arm, and a negated guard
	 * (ifne) fails here. Each path node reaches PSSTyped through these methods only, from
	 * eval and from the other methods the solver side calls on a path: getInsts,
	 * plainInst, fieldInst, compOperand, valueOf and assign, where the class has them;
	 * the calls that these methods make are not followed, as their typed arm reaches the
	 * typed evaluation by design (receiverType, which arguments calls).
	 * ConstraintSideTest shows the values of the constraint arm of bound, actual and
	 * subscript. The constraint arm of arguments has no such pin: a constraint rejects
	 * each built-in method that takes an argument right after its arguments are
	 * evaluated, so the two arms give the same output. A method that only finds the
	 * declared types that give names their expected type (methodParameterTypes, PSS 3.1
	 * Section 8.4.3) is reached from both arms by design, as a name resolves to the same
	 * item in either; it evaluates nothing, and its calls are not followed either.
	 */
	@Test
	void pathsChooseByTheContext() throws Exception {
		Map<String, Set<String>> choosers = new LinkedHashMap<String, Set<String>>();
		choosers.put("pssgen.expr.PSSRefPathExpression", Set.of("bound"));
		choosers.put("pssgen.expr.PSSMemberPathElemExpression",
			Set.of("arguments", "actual", "subscript"));
		Map<String, Set<String>> lookups = Map.of("pssgen.expr.PSSMemberPathElemExpression",
			Set.of("methodParameterTypes"));
		Set<String> entries = Set.of("getInsts", "plainInst", "fieldInst", "compOperand", "valueOf",
			"assign");
		Map<String, Map<String, List<String>>> code =
			disassemble(new ArrayList<String>(choosers.keySet()));
		for (Map.Entry<String, Set<String>> e : choosers.entrySet()) {
			Map<String, List<String>> methods = code.get(e.getKey());
			assertNotNull(methods, e.getKey());
			for (String name : e.getValue()) {
				List<String> lines = methods.get(name);
				assertNotNull(lines, e.getKey() + "." + name);
				assertConstraintArmEvaluates(e.getKey() + "." + name, lines);
			}
			Set<String> start = new LinkedHashSet<String>();
			for (String m : methods.keySet()) {
				if (m.equals("eval") || m.startsWith("lambda$eval$") || entries.contains(m))
					start.add(m);
			}
			Set<String> lookup = lookups.getOrDefault(e.getKey(), Set.of());
			for (String name : lookup)
				assertNotNull(methods.get(name), e.getKey() + "." + name);
			Set<String> stop = new LinkedHashSet<String>(e.getValue());
			stop.addAll(lookup);
			Set<String> reach = reached(e.getKey(), methods, start, stop);
			reach.removeAll(stop);
			Set<String> others = new LinkedHashSet<String>();
			for (String m : reach) {
				if (!typedIn(e.getKey(), methods, Set.of(m)).isEmpty())
					others.add(m);
			}
			assertEquals(Set.of(), others, e.getKey());
		}
	}

	/**
	 * The instruction after the call of inConstraint is ifeq; the instructions before its
	 * target call eval or make a lambda, refer to no PSSTyped method and end in a return;
	 * an instruction from the target on refers to PSSTyped.
	 */
	private static void assertConstraintArmEvaluates(String where, List<String> lines) {
		int ask = indexOf(lines, "inConstraint:()Z");
		assertTrue(ask >= 0 && ask + 1 < lines.size(), where + ": " + lines);
		Matcher jump = BRANCH.matcher(lines.get(ask + 1));
		assertTrue(jump.matches() && jump.group(2).equals("ifeq"), where + ": " + lines);
		int target = Integer.parseInt(jump.group(3));
		List<String> arm = new ArrayList<String>();
		List<String> rest = new ArrayList<String>();
		for (String l : lines.subList(ask + 2, lines.size()))
			(offset(l) < target ? arm : rest).add(l);
		assertFalse(arm.isEmpty(), where + ": " + lines);
		assertTrue(arm.stream().anyMatch(l -> l.contains(".eval:") || l.contains("InvokeDynamic")),
			where + ": " + arm);
		assertTrue(arm.stream().noneMatch(l -> l.contains("pssgen/expr/PSSTyped.")),
			where + ": " + arm);
		assertTrue(BRANCH.matcher(arm.get(arm.size() - 1)).matches()
			&& arm.get(arm.size() - 1).endsWith("return"), where + ": " + arm);
		assertTrue(rest.stream().anyMatch(l -> l.contains("pssgen/expr/PSSTyped.")),
			where + ": " + rest);
	}

	/** The bytecode offset of an instruction line of javap -c. */
	private static int offset(String line) {
		return Integer.parseInt(line.substring(0, line.indexOf(':')));
	}

	/** The index of the first line that contains text, or -1. */
	private static int indexOf(List<String> lines, String text) {
		for (int i = 0; i < lines.size(); i++) {
			if (lines.get(i).contains(text))
				return i;
		}
		return -1;
	}

	/**
	 * The domain bound node is exempt because its eval and linear refer to the typed
	 * evaluation; PSSLinear.of calls linear, a method of the node, and PSSLinear itself
	 * refers to no typed method or type (theSolverSideRefersToNoTypedEvaluation).
	 */
	@Test
	void theBoundNodeIsTyped() throws Exception {
		Map<String, Map<String, List<String>>> code =
			disassemble(List.of("pssgen.expr.PSSDomainBoundExpression", "pssgen.expr.PSSLinear"));
		Map<String, List<String>> bound = code.get("pssgen.expr.PSSDomainBoundExpression");
		assertFalse(typedIn("PSSDomainBoundExpression", bound, Set.of("eval")).isEmpty());
		assertFalse(typedIn("PSSDomainBoundExpression", bound, Set.of("linear")).isEmpty());
		assertTrue(code.get("pssgen.expr.PSSLinear").get("of").stream()
			.anyMatch(l -> l.contains("Method pssgen/expr/PSSDomainBoundExpression.linear:")));
	}

	/**
	 * The signed number node and the signed cast node are exempt because their eval calls
	 * PSSComparisonContext.unsigned, which reads the types of the operands of their
	 * comparison. It reads types only: no method of PSSComparisonContext refers to the typed
	 * evaluation of an expression (evalAt, PSSTypedArith). The nodes themselves refer to no
	 * typed member and have no evalAt or selfType of their own, so their typed evaluation is
	 * that of the literal and of the cast.
	 */
	@Test
	void theComparisonNodesReadTypesOnly() throws Exception {
		String context = "pssgen.expr.PSSComparisonContext";
		List<String> nodes = List.of("pssgen.expr.PSSSignedNumberExpression", "pssgen.expr.PSSSignedCastExpression");
		String operation = "pssgen.expr.PSSComparedOperationExpression";
		List<String> names = new ArrayList<String>(nodes);
		names.add(context);
		names.add(operation);
		Map<String, Map<String, List<String>>> code = disassemble(names);
		Map<String, List<String>> ctx = code.get(context);
		assertFalse(typedIn("PSSComparisonContext", ctx, Set.of("unsigned")).isEmpty());
		Pattern evaluation = Pattern.compile("PSSTypedArith|[. ]evalAt:");
		List<String> typed = typedIn("PSSComparisonContext", ctx, ctx.keySet());
		assertEquals(List.of(), typed.stream().filter(l -> evaluation.matcher(l).find()).collect(Collectors.toList()));
		for (String cls : nodes) {
			Map<String, List<String>> node = code.get(cls);
			assertTrue(node.get("eval").stream()
				.anyMatch(l -> l.contains("Method pssgen/expr/PSSComparisonContext.unsigned:")), cls);
			assertEquals(List.of(), typedIn(cls, node, node.keySet()), cls);
			assertFalse(node.containsKey("evalAt"), node.keySet().toString());
			assertFalse(node.containsKey("selfType"), node.keySet().toString());
		}
		Map<String, List<String>> node = code.get(operation);
		assertTrue(node.get("eval").stream()
			.anyMatch(l -> l.contains("Method pssgen/expr/PSSComparisonContext.result:")), operation);
		assertEquals(List.of(), typedIn(operation, node, Set.of("eval", "unsigned")), operation);
	}

	/**
	 * The compared path node is exempt because its eval reads the type of its path and
	 * calls PSSComparisonContext.unsigned (see theComparisonNodesReadTypesOnly for what that
	 * reads). Its only typed references are that read of selfType and the queries of the
	 * type it gives, and it has no evalAt or selfType of its own, so its typed evaluation is
	 * that of the path.
	 */
	@Test
	void theComparedPathReadsItsTypeOnly() throws Exception {
		String cls = "pssgen.expr.PSSComparedPathExpression";
		Map<String, List<String>> node = disassemble(List.of(cls)).get(cls);
		Set<String> reach = reached("PSSComparedPathExpression", node, Set.of("eval"));
		assertTrue(reach.stream().flatMap(m -> node.getOrDefault(m, List.of()).stream())
			.anyMatch(l -> l.contains("Method pssgen/expr/PSSComparisonContext.unsigned:")), reach.toString());
		List<String> typed = typedIn("PSSComparedPathExpression", node, node.keySet());
		assertFalse(typed.isEmpty());
		Pattern type = Pattern.compile("[. ]selfType:|pssgen/expr/PSSExprType\\.");
		assertEquals(List.of(), typed.stream().filter(l -> !type.matcher(l).find()).collect(Collectors.toList()));
		assertFalse(node.containsKey("evalAt"), node.keySet().toString());
		assertFalse(node.containsKey("selfType"), node.keySet().toString());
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
