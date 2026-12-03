package pssgen.inst;

import pssgen.model.PSSFunctionParameter;
import pssgen.model.PSSPlatformQualifier;
import pssgen.util.PSSMessage;
import pssgen.util.PSSRun;

/**
 * The errors for a write to a static constant. PSS 3.1 Section 18.1.1.1 b) calls the
 * field a static constant, and Section 20.7.3 lists what an assignment in an exec block
 * or a function may set, which a constant is not; Section 20.3.2 passes an aggregate
 * argument by handle, so a write through such a parameter writes the constant too.
 * Section 7.9.4 makes the use of a key a map does not hold illegal, which for a constant
 * map is always a mistake: no write can add the key later.
 * <p>
 * Also the errors for a write to component data: a field that is not declared mutable
 * is not modified once the component tree is constructed (Section 9.1.4.1 e)), and a
 * mutable one is not modified from a target exec block, directly or indirectly (Section
 * 9.1.6). Such a write is checked as a write to a constant is, also through a parameter
 * passed by handle.
 * <p>
 * Also the errors for a write to a const parameter in the body of its function (Section
 * 20.2.3), whatever the caller passes to it: a constant, a literal or a variable.
 */
public final class PSSConstWrite {

	private PSSConstWrite() {
	}

	/**
	 * Returns {@code true} if a write to a specified instance is one that
	 * {@link #checkAssign} or {@link #checkModify} reports. A caller asks before it
	 * builds the text of the write, which no other write needs: a legal write, to a
	 * mutable field among them, costs walks up the containers and builds no text.
	 *
	 * @param target the instance written
	 * @param ctx    the instance where the write is evaluated
	 * @return {@code true} if the write is reported
	 */
	public static boolean reports(PSSInst target, PSSInst ctx) {
		return target.constOf() != null || componentWriteReported(target.componentField(), ctx);
	}

	/**
	 * Reports an assignment to a static constant, or to an element or a field of one,
	 * and an assignment to component data that {@link #reports} reports.
	 *
	 * @param target the instance assigned
	 * @param text   the assignment as written, e.g. "K = 5"
	 * @param ctx    the instance where the assignment is evaluated
	 * @param first  the instance the first name of the assigned path names, or null
	 */
	public static void checkAssign(PSSInst target, String text, PSSInst ctx, PSSInst first) {
		String c = target.constOf();
		if (c == null) {
			checkComponentWrite(target, text, ctx);
			return;
		}
		String what = target.isConstValue() ? "static const" : target.getParent() == null
			? "an element of static const" : "a field of static const";
		PSSMessage.Error("PSS 3.1 Section 20.7.3", "A static constant is never assigned: '" + text + "' writes " + what
			+ " '" + c + "'" + byHandle(first) + sameNameField(c, ctx));
	}

	/**
	 * Reports a call of a method that changes a static constant or a collection in one,
	 * and one that changes component data that {@link #reports} reports.
	 *
	 * @param target the instance the method is called on
	 * @param text   the call as written, e.g. "L.push_back(2)"
	 * @param ctx    the instance where the call is evaluated
	 * @param first  the instance the first name of the path names, or null
	 */
	public static void checkModify(PSSInst target, String text, PSSInst ctx, PSSInst first) {
		String c = target.constOf();
		if (c == null) {
			checkComponentWrite(target, text, ctx);
			return;
		}
		PSSMessage.Error("PSS 3.1 Section 20.7.3", "A static constant is never modified: '" + text + "' modifies static const '"
			+ c + "'" + byHandle(first) + sameNameField(c, ctx));
	}

	/**
	 * Returns {@code true} if ctx is evaluated in the body of a function that has a
	 * const parameter: the innermost function invocation that holds ctx, or ctx itself,
	 * has one. A caller asks before it looks for the const parameter a write names.
	 *
	 * @param ctx the instance where a write is evaluated
	 * @return {@code true} in the body of a function with a const parameter
	 */
	public static boolean inConstParameterBody(PSSInst ctx) {
		for (PSSInst i = ctx; i != null; i = i.getContainer())
			if (i instanceof PSSFunctionInst)
				return ((PSSFunctionInst) i).hasConstParameter();
		return false;
	}

	/**
	 * Returns the const parameter that first is the instance of in its function
	 * invocation, or null. A local variable that hides the parameter is no such instance.
	 *
	 * @param first the instance the first name of a path names, or null
	 * @return the const parameter, or null
	 */
	public static PSSFunctionParameter constParameter(PSSInst first) {
		if (first == null || !(first.getParent() instanceof PSSFunctionInst))
			return null;
		return ((PSSFunctionInst) first.getParent()).constParameter(first);
	}

	/**
	 * Reports an assignment to a const parameter, or to an element or a field of one, in
	 * the body of its function (PSS 3.1 Section 20.2.3). first is the instance the first
	 * name of the assigned path names; the assignment is reported when that is a const
	 * parameter and target is the parameter, the instance it refers to, or part of
	 * either, and not when target is a value computed from the parameter.
	 *
	 * @param target the instance assigned
	 * @param text   the assignment as written, e.g. "x = 5"
	 * @param first  the instance the first name of the assigned path names, or null
	 */
	public static void checkConstParameterAssign(PSSInst target, String text, PSSInst first) {
		String what = partOfConstParameter(target, first);
		if (what != null)
			PSSMessage.Error("PSS 3.1 Section 20.2.3", "A const parameter is never assigned in the function body: '" + text
				+ "' writes " + what);
	}

	/**
	 * Reports a call of a method that changes a const parameter or a collection in one,
	 * in the body of its function (PSS 3.1 Section 20.2.3), as
	 * {@link #checkConstParameterAssign} reports an assignment.
	 *
	 * @param target the instance the method is called on
	 * @param text   the call as written, e.g. "l.push_back(2)"
	 * @param first  the instance the first name of the path names, or null
	 */
	public static void checkConstParameterModify(PSSInst target, String text, PSSInst first) {
		String what = partOfConstParameter(target, first);
		if (what != null)
			PSSMessage.Error("PSS 3.1 Section 20.2.3", "A const parameter is never modified in the function body: '" + text
				+ "' modifies " + what);
	}

	/**
	 * "const parameter 'x' of 'f'", or "an element of" or "a field of" that, when first is
	 * a const parameter and target is it, the instance it refers to, or held by either;
	 * null otherwise. An element has no parent, as in {@link #checkAssign}.
	 */
	private static String partOfConstParameter(PSSInst target, PSSInst first) {
		PSSFunctionParameter param = constParameter(first);
		if (param == null)
			return null;
		PSSInst referent = first instanceof PSSRefInst ? ((PSSRefInst) first).referenceOrNull() : null;
		String name = "const parameter '" + param.getID() + "' of '" + ((PSSFunctionInst) first.getParent()).name() + "'";
		if (target == first || (referent != null && target == referent))
			return name;
		for (PSSInst i = target.getContainer(); i != null; i = i.getContainer())
			if (i == first || (referent != null && i == referent))
				return (target.getParent() == null ? "an element of " : "a field of ") + name;
		return null;
	}

	/**
	 * Reports an element access with a key that a constant map does not hold.
	 *
	 * @param map  the map, a static constant or part of one
	 * @param text the access as written, e.g. "G[\"A\"]"
	 * @param ctx  the instance where the access is evaluated
	 */
	public static void missingKey(PSSInst map, String text, PSSInst ctx) {
		String c = map.constOf();
		PSSMessage.Error("PSS 3.1 Section 7.9.4", "A key that a map does not hold references no element: '" + text
			+ "' on static const '" + c + "'" + sameNameField(c, ctx));
	}

	/**
	 * Reports a write to a component data field that is not declared mutable once the
	 * component tree is constructed, and one to mutable component data evaluated in a
	 * target exec block.
	 *
	 * @param target the instance written
	 * @param text   the write as written
	 * @param ctx    the instance where the write is evaluated
	 */
	private static void checkComponentWrite(PSSInst target, String text, PSSInst ctx) {
		PSSInst field = target.componentField();
		if (!componentWriteReported(field, ctx))
			return;
		if (field.isMutableField())
			PSSMessage.Error("PSS 3.1 Section 9.1.6", "A mutable component field is not modified from a target exec block: '"
				+ text + "'");
		else
			PSSMessage.Error("PSS 3.1 Section 9.1.4.1 (e)", "The component field '" + field.componentPath()
				+ "' is not declared mutable and shall not be modified after the component tree is constructed"
				+ " (PSS 3.1 Section 9.1.6): '" + text + "'");
	}

	/**
	 * True when a write to field, a component data field or null for other data, is
	 * reported: a field without mutable once the component tree is constructed, a
	 * mutable one in a target exec block.
	 */
	private static boolean componentWriteReported(PSSInst field, PSSInst ctx) {
		if (field == null)
			return false;
		if (field.isMutableField())
			return PSSPlatformQualifier.inTargetExec(ctx);
		PSSRun run = ctx.runOrNull();
		return run != null && run.isConstructed();
	}

	/** ", passed to 'f' by handle (...)" when first is an aggregate parameter of a function. */
	private static String byHandle(PSSInst first) {
		if (!(first instanceof PSSRefInst) || !(first.getParent() instanceof PSSFunctionInst))
			return "";
		return ", passed to '" + first.getParent().getTypeModel().getId() + "' by handle (PSS 3.1 Section 20.3.2)";
	}

	/**
	 * "; the component field of the same name is 'pss_top.G'" when the root component of
	 * ctx has a field with the constant's simple name, which a model that keeps a
	 * constant and a component field of one name may have meant.
	 */
	private static String sameNameField(String const_name, PSSInst ctx) {
		String simple = const_name.substring(const_name.lastIndexOf(':') + 1);
		PSSInst top = ctx;
		while (top != null && top.getContainer() != null)
			top = top.getContainer();
		if (!(top instanceof PSSComponentInst))
			return "";
		PSSInst field = top.findChild(simple);
		if (field == null || field.constOf() != null)
			return "";
		return "; the component field of the same name is '" + top.getId() + "." + simple + "'";
	}
}
