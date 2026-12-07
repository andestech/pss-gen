package pssgen.util;

import java.io.PrintStream;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

/**
 * Everything one generation run owns: its options, its messages, its random source
 * and its output file. PSSGenMain creates one per run; the frontend holds it, an
 * instance reaches it through its root instance (PSSInst.run()), and values and
 * domains get the PSSRandom or PSSLog they need as an argument. Nothing of a run is
 * kept in a static field, so runs in one JVM do not see each other.
 * <p>
 * A run also knows which static constants it is evaluating (PSS 3.1 Section 8.2): the
 * initializer of a constant may call a function that reads another constant, so the
 * evaluations nest. The stack of these evaluations and of the functions they call
 * finds a constant that depends on itself and names the constant in messages.
 */
public final class PSSRun {
	private final PSSOptions m_options;
	private final PSSLog m_log;
	private final PSSRandom m_random;
	private final PSSTest m_test;

	/** one static constant under evaluation, or one function it calls */
	private static final class Frame {
		final String name;
		/** the declaration as written, e.g. "K = mk(3)"; null for a function */
		final String text;
		/** the place of the declaration in the source order (see sourceOrder), or -1 */
		final long order;
		/** true while the initializer expression itself is evaluated (see constExpression) */
		boolean expr;

		Frame(String name, String text, long order) {
			this.name = name;
			this.text = text;
			this.order = order;
		}
	}

	/** innermost first */
	private final Deque<Frame> m_const_frames = new ArrayDeque<Frame>();

	/** the number of pre_solve exec blocks under evaluation */
	private int m_pre_solve;

	/** the number of target-template exec blocks whose mustaches are under evaluation */
	private int m_target_template;

	/** true once the init_down and init_up exec blocks of the whole component tree have run */
	private boolean m_constructed;

	/**
	 * the first function call or action traversal that recorded that the stack of the
	 * Java VM ran out, i.e. the innermost one that had the room to; null while none has
	 */
	private Object m_stack_end;

	/** the function calls and the traversals of sub-actions that recorded it */
	private int m_stack_calls, m_stack_traversals;

	/** A run whose messages and reports go to out. */
	public PSSRun(PrintStream out) {
		m_options = new PSSOptions();
		m_log = new PSSLog(out);
		m_random = new PSSRandom(m_log);
		m_test = new PSSTest(m_log);
	}

	public PSSOptions options() {
		return m_options;
	}
	public PSSLog log() {
		return m_log;
	}

	/**
	 * Returns the random source. A constant expression has no random values (PSS 3.1
	 * Sections 8.2, 19.1.2): a draw while a constant is evaluated would make the
	 * constant, and the rest of the run, depend on which statement reads it first.
	 */
	public PSSRandom random() {
		return random(null);
	}

	/**
	 * Returns the random source for a use that a message can name.
	 *
	 * @param what the construct that draws, e.g. "shuffle()", or null
	 */
	public PSSRandom random(String what) {
		if (inConstEvaluation()) {
			String fn = constFunction();
			PSSMessage.ErrorInConst("PSS 3.1 Section 8.2", "A constant expression has no random values: '" + constText()
				+ "'" + (what != null ? " calls '" + what + "'" : " draws a random value")
				+ (fn != null ? " in '" + fn + "'" : ""));
		}
		return m_random;
	}
	public PSSTest test() {
		return m_test;
	}

	/** the input files in the order they are read, each with its rank */
	private final Map<String, Integer> m_sources = new HashMap<String, Integer>();

	/**
	 * Records that an input file is read: the files read earlier come first in the
	 * source order.
	 *
	 * @param file the file name, as the locations of its declarations write it
	 */
	public void readSource(String file) {
		m_sources.putIfAbsent(file, m_sources.size());
	}

	/**
	 * Returns the place of a location in the source order of the run: a file read earlier
	 * comes first, and within a file a place written earlier.
	 *
	 * The order of two files is not a declaration order (see sameSource).
	 *
	 * @param where a location as "file:line:col: ", as the parser writes it
	 * @return a number that is larger for a later place, or -1 for a location in no file
	 *         the run read or of another form
	 */
	public long sourceOrder(String where) {
		if (where == null)
			return -1;
		String w = where.endsWith(": ") ? where.substring(0, where.length() - 2) : where;
		int c = w.lastIndexOf(':');
		int l = c < 0 ? -1 : w.lastIndexOf(':', c - 1);
		Integer file = l <= 0 ? null : m_sources.get(w.substring(0, l));
		if (file == null)
			return -1;
		try {
			long line = Long.parseLong(w.substring(l + 1, c));
			long col = Long.parseLong(w.substring(c + 1));
			return ((long) file << 40) | (Math.min(line, 0xFFFFFF) << 16) | Math.min(col, 0xFFFF);
		} catch (NumberFormatException e) {
			return -1;
		}
	}

	/**
	 * True when two places of sourceOrder are in the same file. All input files form one
	 * multi-file source unit, whose file order PSS 3.1 Section 18 leaves to the tool, and the
	 * files of a -y directory are read in the order the file system lists them; so a
	 * declaration order holds only within a file.
	 */
	public static boolean sameSource(long a, long b) {
		return a >= 0 && b >= 0 && (a >>> 40) == (b >>> 40);
	}

	/** the state that packages above util keep for this run, one object per class */
	private final Map<Class<?>, Object> m_state = new HashMap<Class<?>, Object>();

	/**
	 * The state of the given class that a package above util keeps for this run, which
	 * util cannot name.
	 *
	 * @param <T>  the class of the state
	 * @param type the class of the state
	 * @param make makes the state on its first use
	 * @return the state
	 */
	public <T> T state(Class<T> type, Supplier<T> make) {
		return type.cast(m_state.computeIfAbsent(type, k -> make.get()));
	}

	/**
	 * Starts the evaluation of a static constant.
	 *
	 * @param name the constant's name
	 * @param text its declaration as written, e.g. "K = mk(3)"
	 */
	public void enterConst(String name, String text) {
		enterConst(name, text, -1);
	}

	/**
	 * Starts the evaluation of a static constant declared at a known place.
	 *
	 * @param name  the constant's name
	 * @param text  its declaration as written, e.g. "K = mk(3)"
	 * @param order its place in the source order (see sourceOrder), or -1
	 */
	public void enterConst(String name, String text, long order) {
		m_const_frames.push(new Frame(name, text, order));
	}

	/** Ends the evaluation that {@link #enterConst} started last. */
	public void leaveConst() {
		m_const_frames.pop();
	}

	/**
	 * Records a call of a function while a constant is evaluated; does nothing
	 * otherwise.
	 *
	 * @param name the function's name
	 * @return true when the call is recorded and {@link #leaveFunction} must follow
	 */
	public boolean enterFunction(String name) {
		if (!inConstEvaluation())
			return false;
		m_const_frames.push(new Frame(name, null, -1));
		return true;
	}

	/** Ends the call that {@link #enterFunction} recorded last. */
	public void leaveFunction() {
		m_const_frames.pop();
	}

	/** Starts the evaluation of a pre_solve exec block. */
	public void enterPreSolve() {
		m_pre_solve++;
	}

	/** Ends the evaluation that {@link #enterPreSolve} started last. */
	public void leavePreSolve() {
		m_pre_solve--;
	}

	/**
	 * True while a pre_solve exec block, or a function it calls, is evaluated: handle-type
	 * fields are null handles then (PSS 3.1 Section 13.4.12).
	 */
	public boolean inPreSolve() {
		return m_pre_solve > 0;
	}

	/** Starts the evaluation of the mustaches of a target-template exec block. */
	public void enterTargetTemplate() {
		m_target_template++;
	}

	/** Ends the evaluation that {@link #enterTargetTemplate} started last. */
	public void leaveTargetTemplate() {
		m_target_template--;
	}

	/**
	 * True while the mustaches of a target-template exec block (PSS 3.1 Section 20.5),
	 * or a function they call, are evaluated: that code runs in a target exec block.
	 */
	public boolean inTargetTemplate() {
		return m_target_template > 0;
	}

	/**
	 * Ends the construction of the component tree: the init_down and init_up exec blocks
	 * of all its components have run (PSS 3.1 Section 9.1.4.1 d), Section 20.1.3).
	 */
	public void endConstruction() {
		m_constructed = true;
	}

	/**
	 * True once the component tree is constructed, after which a component data field
	 * that is not declared mutable is not modified (PSS 3.1 Sections 9.1.4.1 e), 9.1.6).
	 */
	public boolean isConstructed() {
		return m_constructed;
	}

	/**
	 * Records that the stack of the Java VM ran out while construct was open: a function
	 * call when call is true, else the traversal of a sub-action. Every such construct
	 * records itself on the way out, the innermost first. It runs on a stack that is
	 * nearly full, so it calls nothing; a construct whose own recording finds no room
	 * is left out, which makes the counts lower bounds.
	 */
	public void stackRanOut(Object construct, boolean call) {
		if (m_stack_end == null)
			m_stack_end = construct;
		if (call)
			m_stack_calls++;
		else
			m_stack_traversals++;
	}

	/** The first construct that recorded the end of the stack (see stackRanOut), or null. */
	public Object stackEnd() {
		return m_stack_end;
	}

	/** How many function calls were open when the stack ran out. */
	public int stackCalls() {
		return m_stack_calls;
	}

	/** How many traversals of sub-actions were open when the stack ran out. */
	public int stackTraversals() {
		return m_stack_traversals;
	}

	/** the constructs under evaluation that locate an [INT-OVERFLOW] warning, innermost first */
	private final Deque<String> m_sites = new ArrayDeque<String>();

	/** True when -warn_int_overflow asks for the [INT-OVERFLOW] warnings (see intOverflow). */
	public boolean warnsIntOverflow() {
		return m_options.warnIntOverflow();
	}

	/**
	 * Starts the evaluation of a construct written at where: a procedural statement, a
	 * declaration with an initializer or a function call. The innermost construct is the
	 * site of an [INT-OVERFLOW] warning. A caller enters a site only when
	 * warnsIntOverflow() and leaves it on every exit.
	 *
	 * @param where the location as "file:line:col: ", or empty
	 */
	public void enterSite(String where) {
		m_sites.push(where == null ? "" : where);
	}

	/** Ends the construct that {@link #enterSite} started last. */
	public void leaveSite() {
		m_sites.pop();
	}

	/**
	 * Reports a value that an integer store or operator does not keep, at the innermost
	 * site, once per site and subject, when warnsIntOverflow(). Outside any site nothing
	 * is reported: a constraint, which is solved on unbounded integers, is evaluated
	 * outside the statements and declarations.
	 *
	 * @param subject what is stored into or evaluated, the same for every value
	 * @param msg     the text after the location
	 */
	public void intOverflow(String subject, String msg) {
		if (!warnsIntOverflow() || m_sites.isEmpty())
			return;
		String where = m_sites.peek();
		m_log.WarningOnce("[INT-OVERFLOW] " + where + subject, "[INT-OVERFLOW] " + where + msg);
	}

	/** the number of const frames where a lookup of probing() runs, or -1 outside one */
	private int m_probe_depth = -1;

	/**
	 * Runs lookup as a probe: a name that an operand of a comparison resolves to by scope
	 * only to give the other operand an expected type is not what the operand references
	 * when its own expected type resolves it otherwise (PSS 3.1 Section 18.3 a)), so it is
	 * no reference of PSS 3.1 Section 18.2 c). A constant that the probe evaluates is
	 * one frame deeper, and the references of its initializer are checked.
	 *
	 * @param <T>    what lookup returns
	 * @param lookup the lookup
	 * @return what lookup returns
	 */
	public <T> T probing(Supplier<T> lookup) {
		int outer = m_probe_depth;
		m_probe_depth = m_const_frames.size();
		try {
			return lookup.get();
		} finally {
			m_probe_depth = outer;
		}
	}

	/** True while a lookup of probing() runs, outside a constant it evaluates. */
	public boolean inProbe() {
		return m_probe_depth == m_const_frames.size();
	}

	/** True while the initializer of a static constant is evaluated. */
	public boolean inConstEvaluation() {
		return !m_const_frames.isEmpty();
	}

	/**
	 * True when the expression evaluated now belongs to the initializer itself, not to
	 * the body of a function it calls.
	 */
	public boolean inConstInitializer() {
		return inConstEvaluation() && m_const_frames.peek().text != null;
	}

	/** The declaration of the innermost constant under evaluation, e.g. "K = mk(3)"; null if none. */
	public String constText() {
		for (Frame f : m_const_frames) {
			if (f.text != null)
				return f.text;
		}
		return null;
	}

	/**
	 * The place in the source order of the constant whose initializer expression is
	 * evaluated now (see constExpression); -1 in the body of a function it calls, outside
	 * the expression, or when the place is not known.
	 */
	public long constOrder() {
		Frame f = m_const_frames.peek();
		return f == null || f.text == null || !f.expr ? -1 : f.order;
	}

	/**
	 * Marks the start or the end of the evaluation of the initializer expression of the
	 * constant that {@link #enterConst} started last. Outside it, while the value of the
	 * constant is made, the initializers of the fields of its type are evaluated, which
	 * are no initializer of a constant.
	 *
	 * @param on true at the start, false at the end
	 */
	public void constExpression(boolean on) {
		Frame f = m_const_frames.peek();
		if (f != null && f.text != null)
			f.expr = on;
	}

	/** The function the evaluation is in now; null in the initializer itself. */
	public String constFunction() {
		Frame f = m_const_frames.peek();
		return f == null || f.text != null ? null : f.name;
	}

	/**
	 * Returns how a constant under evaluation depends on itself, e.g.
	 * "'A = f(1)' -> f() -> B -> A".
	 *
	 * @param name a constant's name
	 * @return the chain, or null when that constant is not under evaluation
	 */
	public String constChain(String name) {
		List<Frame> inward = new ArrayList<Frame>();
		for (Frame f : m_const_frames) {
			inward.add(0, f);
			if (f.text != null && f.name.equals(name)) {
				StringBuilder sb = new StringBuilder("'" + f.text + "'");
				for (Frame g : inward.subList(1, inward.size()))
					sb.append(" -> ").append(g.text == null ? g.name + "()" : g.name);
				return sb.append(" -> ").append(name).toString();
			}
		}
		return null;
	}
}
