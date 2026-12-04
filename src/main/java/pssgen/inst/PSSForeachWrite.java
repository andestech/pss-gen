package pssgen.inst;

import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;

import pssgen.util.PSSMessage;

/**
 * The errors for a change made within the body of a procedural foreach statement to
 * what the statement iterates (PSS 3.1 Section 20.7.8.1 g)). The iterator and the index
 * variables are read-only, so neither they nor a part of them (a field, an element, a
 * bit-select) is written. The contents of the iterated collection do not change: it is
 * not assigned as a whole and no method that changes it is called on it, also from a
 * function the body calls. A write to an element through the collection, `dst[i] = x`,
 * stays legal, as Example 291 (Section 20.2.3) writes one in a foreach over dst.
 */
public final class PSSForeachWrite {

	private static final String RULE = "PSS 3.1 Section 20.7.8.1 (g)";

	/**
	 * The number of procedural foreach statements with an iterator variable whose body
	 * runs now, over all runs; a write looks up the first name of its path only while
	 * one runs.
	 */
	private static final AtomicInteger s_iterators = new AtomicInteger();

	private PSSForeachWrite() {
	}

	/** Marks the start of the body runs of a foreach statement with an iterator variable. */
	public static void iteratorBegin() {
		s_iterators.incrementAndGet();
	}

	/** Marks the end of what {@link #iteratorBegin()} started. */
	public static void iteratorEnd() {
		s_iterators.decrementAndGet();
	}

	/**
	 * Reports a write to target when it is a foreach variable or a part of one, or a
	 * collection a foreach statement iterates now. An iterator of a struct or collection
	 * element type is an alias of the element (Section 20.7.8.1 c)), so a write through
	 * it reaches the element; the first name of the written path tells such a write from
	 * one through the collection.
	 *
	 * @param target the instance written, or the instance a changing method is called on
	 * @param text   the write as written, e.g. "it.f = 7" or "l.delete(i)"
	 * @param first  the instance the first name of the written path names, or null;
	 *               looked up only while the body of a foreach statement with an
	 *               iterator variable runs
	 */
	public static void check(PSSInst target, String text, Supplier<PSSInst> first) {
		PSSInst v = target.foreachVariableOf();
		if (v == null && s_iterators.get() > 0) {
			PSSInst f = first.get();
			if (f != null && f.foreachVariable() != null)
				v = f;
		}
		if (v != null)
			PSSMessage.Error(RULE, "The " + v.foreachVariable() + " variable '" + v.getId()
				+ "' of a foreach statement is read-only and shall not be changed within the foreach body: '"
				+ text + "'");
		PSSInst c = target.iteratedCollection();
		if (c != null)
			PSSMessage.Error(RULE, "The collection '" + c.foreachText()
				+ "' that a foreach statement iterates shall not be changed within the foreach body: '" + text + "'");
	}
}
