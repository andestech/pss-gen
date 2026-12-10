package pssgen.expr;

import java.math.BigInteger;
import java.util.*;
import java.util.function.Predicate;
import java.util.stream.Collectors;

import pssgen.inst.PSSActionInst;
import pssgen.inst.PSSArrayInst;
import pssgen.inst.PSSComponentInst;
import pssgen.inst.PSSComponentRefInst;
import pssgen.inst.PSSConstWrite;
import pssgen.inst.PSSEnumInst;
import pssgen.inst.PSSFlowRefInst;
import pssgen.inst.PSSForeachWrite;
import pssgen.inst.PSSFunctionInst;
import pssgen.inst.PSSIAggregate;
import pssgen.inst.PSSInst;
import pssgen.inst.PSSIntInst;
import pssgen.inst.PSSListInst;
import pssgen.inst.PSSMapInst;
import pssgen.inst.PSSNamespaceInst;
import pssgen.inst.PSSEntityRefInst;
import pssgen.inst.PSSRefInst;
import pssgen.inst.PSSScope;
import pssgen.inst.PSSSetInst;
import pssgen.inst.PSSStaticConstInst;
import pssgen.inst.PSSStringInst;
import pssgen.inst.PSSStructInst;
import pssgen.model.PSSAccess;
import pssgen.model.PSSActionModel;
import pssgen.model.PSSComponentModel;
import pssgen.model.PSSDataTypeModel;
import pssgen.model.PSSEnumModel;
import pssgen.model.PSSExecKind;
import pssgen.model.PSSFunctionModel;
import pssgen.model.PSSFunctionParameter;
import pssgen.model.PSSLexicalScope;
import pssgen.model.PSSModel;
import pssgen.model.PSSPlatformQualifier;
import pssgen.model.PSSRefModel;
import pssgen.model.PSSStructModel;
import pssgen.util.PSSException;
import pssgen.util.PSSMessage;
import pssgen.util.PSSRun;
import pssgen.value.PSSIntVal;
import pssgen.value.PSSRefVal;
import pssgen.value.PSSStringVal;
import pssgen.value.PSSVal;

/**
 * A {@code PSSMemberPathElemExpression} contains an identifier, an optional
 * list of function parameters, and an optional index. It may has a parent or a
 * child or both if it is used in a hierarchical reference path.
 */
public class PSSMemberPathElemExpression extends PSSExpression {

    /** the parent of this expression */
    PSSMemberPathElemExpression m_parent;

    /** the child of this expression */
    PSSMemberPathElemExpression m_child;

    /** the identifier */
    String m_id;

    /** the optional list of function parameters */
    List<PSSExpression> m_function_parameter_list;

    /**
     * the subscripts of this element, in the order they apply, each to the element the
     * ones before it select (PSS 3.1 Section 8.6.2); empty when it has none
     */
    private ArrayList<PSSExpression> m_indexes = new ArrayList<>();

    /** where the path is written, which decides how its first element is resolved */
    private final PSSScope.Context m_context;

    /** Where a path that ends in a slice {@code [a..b]} is used. */
    public enum SliceUse {
        /** the collection of 'in', which may be an array slice (PSS 3.1 Section 8.5.9) */
        IN_COLLECTION,
        /** any other end of a reference path, where only a string may be sliced (PSS 3.1 Section 8.6.3) */
        OTHER
    }

    /** where the slice {@code [a..b]} that ends this element is used; null without one */
    private SliceUse m_slice;

    /**
     * The location of the path in the source, as the prefix "file:line:col: " of a
     * message, empty for a path parsed from no file, and its text up to this element,
     * for the message of a slice or of a method that PSSGen does not implement; null
     * when none was recorded. They are not part of the model.
     */
    private transient String m_where;
    private transient String m_source;

    /**
     * The type or package whose body the path is written in, which an attribute that is
     * not public is checked against (PSS 3.1 Section 17.4); null for a path that PSSGen
     * makes itself, which is not checked.
     */
    private PSSModel m_accessor;

    /**
     * The lexical scope the path is written in, whose imports its names see (PSS 3.1
     * Section 18.1.3): also where the instance it is evaluated at is declared elsewhere,
     * as for an in-line constraint, a default parameter value or a struct constraint.
     * Null for a path that PSSGen makes itself, which takes the scope of that instance.
     * It is not part of the model.
     */
    private transient PSSLexicalScope m_lexical;

    /**
     * The expected type of this element, a bare name, where its context gives it one (PSS
     * 3.1 Section 8.4.3, see PSSExpected.attach); null elsewhere. It is not part of the
     * model.
     */
    private transient PSSExpected.Type m_expected;

    /**
     * For a call, the type of each parameter while its arguments are evaluated, the
     * expected type of the argument (PSS 3.1 Section 8.4.3, see argType); null outside.
     * It is not part of the model.
     */
    private transient PSSModel[] m_arg_types;

    /**
     * The location of the call that this element makes, as the prefix "file:line:col: " of
     * the messages about its parameters and its returned value; null when none was
     * recorded. It is not part of the model.
     */
    private transient String m_call_where;

    /** set by setAddsKey(); follows from the assignment that holds the path */
    private transient boolean m_adds_key;

    /** the string methods of PSS 3.1 Section 7.6.3 that PSSGen does not implement */
    private static final Set<String> STRING_METHODS = Set.of("size", "find", "find_last", "find_all", "lower",
            "upper", "split", "chars");

    /** the array and list methods of PSS 3.1 Sections 7.9.2.2 and 7.9.3.2 that PSSGen does not implement */
    private static final Set<String> COLLECTION_METHODS = Set.of("join", "str_from_chars");

    /** the built-in attribute of every modeling element (PSS 3.1 Section 9), which PSSGen does not implement */
    public static final String UID = "uid";

    /** the action handle that the label of a 'do' traversal names, which PSSGen does not implement */
    public static final String LABELED_TRAVERSAL_HANDLE =
            "action handle named by the label of a do traversal (PSS 3.1 Section 11.3.1.1)";

    /** a path through the label of a named sub-activity, which PSSGen does not implement */
    public static final String NAMED_SUB_ACTIVITY_REFERENCE =
            "hierarchical reference using a named sub-activity (PSS 3.1 Section 11.8.3)";

    /**
     * Constructs this expression.
     *
     * @param id      the identifier of this expression
     * @param args    the optional list of function parameters of this expression
     * @param idx     the optional index of this expression
     * @param context where the path is written
     */
    public PSSMemberPathElemExpression(String id, List<PSSExpression> args, PSSExpression idx,
            PSSScope.Context context) {
        this(id, args, context, idx == null ? List.of() : List.of(idx));
    }

    /**
     * Constructs this expression.
     *
     * @param id      the identifier of this expression
     * @param args    the optional list of function parameters of this expression
     * @param context where the path is written
     * @param indexes the subscripts of this expression, none for an empty list
     */
    public PSSMemberPathElemExpression(String id, List<PSSExpression> args, PSSScope.Context context,
            List<PSSExpression> indexes) {
        m_id = id;
        m_function_parameter_list = args;
        m_indexes.addAll(indexes);
        m_context = context;
        if (args != null) {
            for (int j = 0; j < args.size(); j++) {
                int k = j;
                PSSExpected.attach(args.get(j), s -> argType(k));
            }
        }
    }

    /**
     * Constructs this expression with a specified identifier.
     *
     * @param id      the identifier of this expression
     * @param context where the path is written
     */
    public PSSMemberPathElemExpression(String id, PSSScope.Context context) {
        this(id, null, null, context);
    }

    /**
     * Tells whether a call of a method of this name may be one of a string, array or
     * list method that PSSGen does not implement, whose message needs the source of the
     * call.
     *
     * @param name the name of the method
     * @return true if it may be
     */
    public static boolean isCollectionMethod(String name) {
        return STRING_METHODS.contains(name) || COLLECTION_METHODS.contains(name);
    }

    /**
     * Marks this element as ending in a slice {@code [a..b]}, which is reported when
     * the path is evaluated.
     *
     * @param use where the path is used
     */
    public void setSlice(SliceUse use) {
        m_slice = use;
    }

    /**
     * Records the source of the path up to this element, for its messages.
     *
     * @param where the location of the path, as "file:line:col: ", or empty
     * @param text  the text of the path up to this element, without white space
     */
    public void setSource(String where, String text) {
        m_where = where;
        m_source = text;
    }

    /**
     * Records the location of a path qualified by a type or package, whose first element
     * does not start the path, when no location was recorded.
     *
     * @param where the location of the path, as "file:line:col: ", or empty
     */
    public void setQualifiedWhere(String where) {
        if (m_where == null)
            m_where = where;
    }

    /** @return where the path is written */
    public PSSScope.Context getContext() {
        return m_context;
    }

    /**
     * Records the lexical scope the path is written in.
     *
     * @param lex the package declaration statement or the global scope of the file
     */
    public void setLexical(PSSLexicalScope lex) {
        m_lexical = lex;
    }

    /**
     * Gives this element, a bare name, the expected type t (see PSSExpected.attach).
     *
     * @param t the expected type
     */
    void expect(PSSExpected.Type t) {
        m_expected = t;
    }

    /**
     * PSS 3.1 Section 18.3 a): the item named m_id of the enum type that is the expected
     * type of this element, a bare name, in ctx; searched before any scope, so the item
     * wins over a field, a constant or an item of another type of that name. Null when
     * the element has no enum expected type with such an item, and while
     * PSSExpected.typeOf types an operand.
     *
     * @param pkg the package that qualifies the path, or null
     * @param ctx the instance where the path is used
     * @return the item, or null
     */
    private PSSInst expectedItem(PSSModel pkg, PSSInst ctx) {
        if (m_expected == null || pkg != null || m_qualified || m_pkg_qualified || PSSExpected.s_typing
                || bareName() == null || !PSSEnumModel.isItemName(m_id))
            return null;
        PSSEnumModel t = PSSExpected.enumOf(m_expected.at(ctx));
        return t == null ? null : t.itemInst(m_id, ctx.runOrNull());
    }

    /**
     * The expected type of argument j of this call: the type of its parameter while the
     * call evaluates its arguments; null elsewhere.
     */
    private PSSModel argType(int j) {
        PSSModel[] types = m_arg_types;
        return types == null || j >= types.length ? null : types[j];
    }

    /**
     * The lexical scope a name of this element is written in.
     *
     * @param var the instance the element is evaluated at
     * @return the recorded scope; else that of var
     */
    public PSSLexicalScope lexicalAt(PSSInst var) {
        return m_lexical != null || var == null ? m_lexical : var.lexicalScope();
    }

    /**
     * The struct or flow or resource object type whose body this element is written in,
     * or null.
     */
    private PSSStructModel writtenInType() {
        return m_accessor instanceof PSSStructModel ? (PSSStructModel) m_accessor : null;
    }

    /** The recorded lexical scope; else fallback, that of the scope the lookup starts at. */
    private PSSLexicalScope lexicalOr(PSSLexicalScope fallback) {
        return m_lexical != null ? m_lexical : fallback;
    }

    /**
     * Records the type or package whose body the path is written in.
     *
     * @param accessor the type or package
     */
    public void setAccessor(PSSModel accessor) {
        m_accessor = accessor;
    }

    /**
     * PSS 3.1 Section 17.4: the attribute inst that this element names is accessed from
     * m_accessor. The type that holds the attribute declares it; a static constant has
     * no holder, and its type or package declares it.
     *
     * @param pkg  the type or package that qualifies this element, or null
     * @param inst the attribute
     */
    private void checkAccess(PSSModel pkg, PSSInst inst) {
        PSSModel owner;
        if (inst instanceof PSSStaticConstInst)
            owner = ((PSSStaticConstInst) inst).scope();
        else
            owner = inst.getParent() == null ? null : inst.getParent().getTypeModel();
        PSSAccess denied = owner == null ? null : owner.deniedAccess(m_id, m_accessor);
        if (denied != null)
            PSSMessage.Error(denied.rule(), pathLocated(denied.message(
                    (pkg != null ? pkg.getHierarchyId() + "::" : "") + textUpToHere(), m_id, owner, m_accessor)));
    }

    /**
     * Records the location of the call that this element makes.
     *
     * @param where the location of the call, as "file:line:col: ", or empty
     */
    public void setCallSite(String where) {
        m_call_where = where;
    }

    /**
     * The location of the call that this element makes.
     *
     * @return the location, as "file:line:col: ", or empty when none was recorded
     */
    public String callSite() {
        return m_call_where == null ? "" : m_call_where;
    }

    /**
     * Makes the index of this element one that adds a key to a map: the element is the
     * left-hand side of an assignment (PSS 3.1 Section 7.9.4).
     */
    public void setAddsKey() {
        m_adds_key = true;
    }

    /** text after the location of the path, when one was recorded */
    private String located(String text) {
        return (m_where == null ? "" : m_where) + text;
    }

    /**
     * text after the location of this element, or else of the path it is in, when one
     * was recorded
     */
    private String pathLocated(String text) {
        return m_where != null ? m_where + text : root().located(text);
    }

    /** Whether this path is written in a member, default or in-line constraint. */
    boolean inConstraint() {
        return m_context == PSSScope.Context.MEMBER_CONSTRAINT || m_context == PSSScope.Context.INLINE_CONSTRAINT;
    }

    /**
     * PSS 3.1 Section 7.9.3.4: the size of a rand list may be read in a constraint only
     * within an iterative constraint on the list. Each iteration of a foreach constraint
     * evaluates its body in a scope of its own inside the scope of the constraint, so the
     * scopes from ctx outward hold every foreach the path is in.
     */
    private static boolean iteratedAt(PSSInst ctx, PSSInst coll) {
        for (PSSInst s = ctx; s != null; s = s.getParent()) {
            if (s instanceof PSSNamespaceInst && ((PSSNamespaceInst) s).iterated() == coll)
                return true;
        }
        return false;
    }

    /** the source of the path up to this element, or its text when none was recorded */
    private String source() {
        return m_source != null ? m_source : textUpToHere();
    }

    /**
     * Stops on a slice of inst, the instance this element names without its slice:
     * PSSGen implements none. A string slice and an array or list slice where PSS 3.1
     * has one are reported as unsupported; a slice of anything else is an error.
     */
    private void rejectSlice(PSSInst inst) {
        if (inst instanceof PSSStringInst)
            PSSMessage.Error("UNSUPPORTED", located(PSSMessage.unsupported("string slice (PSS 3.1 Section 8.6.3)",
                    source())));
        if ((inst instanceof PSSArrayInst || inst instanceof PSSListInst) && m_slice == SliceUse.IN_COLLECTION)
            PSSMessage.Error("UNSUPPORTED", located(PSSMessage.unsupported("array slice (PSS 3.1 Section 8.5.9)",
                    source())));
        rejectMisplacedSlice(located(""), source());
    }

    /**
     * Stops on a slice {@code [a..b]} that PSS 3.1 does not allow where it is written.
     *
     * @param where  the location of the path, as "file:line:col: ", or empty
     * @param source the text of the path up to the slice, without white space
     */
    public static void rejectMisplacedSlice(String where, String source) {
        PSSMessage.Error("PSS 3.1 Section 8.6.3", where + "a slice '[a..b]' applies only to a string, or to an array"
                + " or list as the collection of 'in' or the operand of 'unique': '" + source + "'");
    }

    /**
     * Stops on a slice {@code [a..b]} that is the target of an assignment: PSS 3.1 has
     * no sub-string there (Section 7.6.2) and no array slice outside 'in' and 'unique'.
     *
     * @param where  the location of the path, as "file:line:col: ", or empty
     * @param source the text of the path up to the slice, without white space
     */
    public static void rejectAssignedSlice(String where, String source) {
        PSSMessage.Error("PSS 3.1 Section 7.6.2", where + "a slice '[a..b]' shall not be the target of an"
                + " assignment: '" + source + "'");
    }

    /**
     * Stops when this element names the built-in attribute uid of parent, a modeling
     * element whose type declares no field of that name; returns otherwise. A field
     * named uid of a struct or of a plain data type is no built-in attribute, and a
     * declared field uid that an instance does not hold yet, such as that of an action
     * handle not yet traversed, is a user field: their absence stays the error of an
     * undefined name.
     */
    private void rejectUid(PSSInst parent) {
        if (!m_id.equals(UID) || m_function_parameter_list != null)
            return;
        PSSInst element = parent instanceof PSSComponentRefInst ? ((PSSComponentRefInst) parent).getReference() : parent;
        boolean modeling = element instanceof PSSActionInst || element instanceof PSSComponentInst
                || element instanceof PSSFlowRefInst
                || (element instanceof PSSStructInst
                        && ((PSSStructInst) element).getTypeModel().getStructKind().isObject());
        if (modeling && !element.getTypeModel().declaresField(UID))
            PSSMessage.Error("UNSUPPORTED", located(PSSMessage.unsupported("built-in attribute uid (PSS 3.1 Section 9)",
                    source())));
    }

    /**
     * Stops when this element calls a method of PSS 3.1 that PSSGen does not implement
     * on var; returns otherwise.
     */
    private void rejectMethod(PSSInst var) {
        String label = null;
        if (var instanceof PSSStringInst && STRING_METHODS.contains(m_id))
            label = "string method '" + m_id + "' (PSS 3.1 Section 7.6.3)";
        else if (var instanceof PSSArrayInst && COLLECTION_METHODS.contains(m_id))
            label = "array method '" + m_id + "' (PSS 3.1 Section 7.9.2.2)";
        else if (var instanceof PSSListInst && COLLECTION_METHODS.contains(m_id))
            label = "list method '" + m_id + "' (PSS 3.1 Section 7.9.3.2)";
        if (label != null)
            PSSMessage.Error("UNSUPPORTED", located(PSSMessage.unsupported(label, source())));
    }

    /**
     * Stops on a call of m_id on var, whose type has no method of that name: the methods
     * of a string or a collection are the ones its type defines (PSS 3.1 Sections 7.6.3
     * and 7.9.2.2 to 7.9.5.2), and a function call is valid only for a function that is
     * defined (PSS 3.1 Section 20.2.7).
     */
    private void noSuchMethod(PSSInst var) {
        PSSInst v = var instanceof PSSRefInst && ((PSSRefInst) var).referenceOrNull() != null
                ? ((PSSRefInst) var).referenceOrNull() : var;
        String section = v instanceof PSSArrayInst ? "7.9.2.2" : v instanceof PSSListInst ? "7.9.3.2"
                : v instanceof PSSMapInst ? "7.9.4.2" : v instanceof PSSSetInst ? "7.9.5.2"
                : v instanceof PSSStringInst ? "7.6.3" : "20.2.7";
        PSSMessage.Error("PSS 3.1 Section " + section, pathLocated("'" + m_id + "' is not a method of "
                + PSSRefModel.written(v.getTypeModel()) + ": '" + source() + "'"));
    }

	@Override
	public boolean isRandomable (PSSInst var) {
		return getInst(var).isRandomable();
	}

    /**
     * Returns the parent of this expression.
     *
     * @return the parent of this expression
     */
    public PSSMemberPathElemExpression getParent() {
        return m_parent;
    }

    /**
     * Sets the parent of this expression.
     *
     * @param p the parent of this expression
     */
    public void setParent(PSSMemberPathElemExpression p) {
        m_parent = p;
        if (p != null)
            p.setChild(this);
    }

    /**
     * Appends an expression as the leaf of the hierarchical reference path
     * represented by this expressio.
     *
     * @param l an expression to be the leaf
     */
    public void appendLeaf(PSSMemberPathElemExpression l) {
        PSSMemberPathElemExpression e = this;
        while (e.getChild() != null)
            e = e.getChild();
        l.setParent(e);
    }

    /**
     * Returns the child of this expression.
     *
     * @return the child of this expression
     */
    public PSSMemberPathElemExpression getChild() {
        return m_child;
    }

    /**
     * DO NOT USE THIS FUNCTION. Use {@link #setParent(PSSMemberPathElemExpression)}
     * instead.
     *
     * @param c an expression to be the child of this expression
     */
    private void setChild(PSSMemberPathElemExpression c) {
        m_child = c;
    }

    /**
     * Returns the upper hierarchical ID of this expression. The upper hierarchical
     * ID includes the IDs of all ancestors of this expression and the ID of this
     * expression.
     *
     * @return the upper hierarchical ID of this expression
     */
    public String getUpperHierarchicalID() {
        return m_parent == null ? m_id : (m_parent.getUpperHierarchicalID() + "." + m_id);
    }

    /**
     * Returns the lower hierarchical ID of this expression. The lower hierarchical
     * ID includes the ID of this expression and the IDs of all descendants of this
     * expression.
     *
     * @return the lower hierarchical ID of this expression
     */
    public String getLowerHierarchicalID() {
        return m_child == null ? m_id : (m_id + "." + m_child.getLowerHierarchicalID());
    }

    private PSSInst evalMethod(PSSInst ctx, PSSInst var, String name, List<PSSExpression> args)
            throws NoSuchMethodException {
        /* Evaluate arguments, each with the type of its parameter as its expected type */
        PSSModel[] outer_types = m_arg_types;
        m_arg_types = methodParameterTypes(ctx, var, name, args.size());
        List<PSSVal> vals;
        try {
            vals = arguments(ctx, name, args);
        } finally {
            m_arg_types = outer_types;
        }
        // PSS 3.1 Section 8.5.3: no method of a collection takes a reference
        for (PSSVal v : vals)
            if (PSSRefVal.isNull(v))
                PSSMessage.Error("PSS 3.1 Section 8.5.3", pathLocated("null is given to method '" + name
                        + "', which takes no reference: '" + textUpToHere() + "'"));

        // PSS 3.1 Section 7.9.1: a constraint reads collections, it does not change them
        if (inConstraint() && Boolean.TRUE.equals(var.methodMutates(name)))
            PSSMessage.Error("PSS 3.1 Section 7.9.1", pathLocated(
                    "A method that modifies a collection shall not be used in a constraint: '" + textUpToHere() + "'"));
        // PSS 3.1 Section 11.3.1.2 b): an initializer does not change an action's attributes
        if (m_context == PSSScope.Context.ACTION_INITIALIZER && Boolean.TRUE.equals(var.methodMutates(name)))
            PSSMessage.Error("PSS 3.1 Section 11.3.1.2 (b)", pathLocated(
                    "Initialization statements may not mutate action-level attributes: '" + textUpToHere()
                            + "' modifies a collection"));
        if (inConstraint() && name.equals("size") && var instanceof PSSListInst && ((PSSListInst) var).isRandomized()
                && !iteratedAt(ctx, var)) {
            String list = root().writtenText(m_parent);
            PSSMessage.Error("PSS 3.1 Section 7.9.3.4", pathLocated("The size of rand list '" + list
                    + "' is not random; size() may be used in a constraint only inside a foreach constraint on '"
                    + list + "': '" + textUpToHere() + "'"));
        }

        if (Boolean.TRUE.equals(var.methodMutates(name)) && PSSConstWrite.inConstParameterBody(ctx)) {
            PSSInst first = root().firstInstance(ctx);
            if (PSSConstWrite.constParameter(first) != null)
                PSSConstWrite.checkConstParameterModify(var, textUpToHere(), first);
        }
        if (Boolean.TRUE.equals(var.methodMutates(name)) && PSSConstWrite.reports(var, ctx))
            PSSConstWrite.checkModify(var, textUpToHere(), ctx);
        if (Boolean.TRUE.equals(var.methodMutates(name)))
            PSSForeachWrite.check(var, textUpToHere(), () -> root().firstInstance(ctx));

        /* Invoke method: it reads its receiver */
        PSSPathReads.seen(var);
        PSSInst res = var.evalMethod(name, vals);

        return res;
    }

    /**
     * The parameter types of the built-in method name called with n arguments on var, by
     * the type of the collection var refers to, else by the declared type of the receiver
     * (see PSSDeclaredTypes.parameter); null for an unknown type.
     */
    private PSSModel[] methodParameterTypes(PSSInst ctx, PSSInst var, String name, int n) {
        PSSInst receiver = var;
        while (receiver instanceof PSSRefInst)
            receiver = ((PSSRefInst) receiver).referenceOrNull();
        PSSModel owner = receiver == null ? null : PSSTyped.resolved(receiver.getTypeModel());
        if (owner == null)
            owner = receiverType(ctx);
        if (owner == null || n == 0)
            return null;
        PSSModel[] types = new PSSModel[n];
        for (int j = 0; j < n; j++)
            types[j] = PSSDeclaredTypes.parameter(owner, name, j, n);
        return types;
    }

    /**
     * The function call that getContextExecKind takes the exec kind from, or null when it
     * takes it from an exec block.
     */
    private static PSSFunctionInst contextFunction(PSSInst inst) {
        for (; inst != null; inst = inst.getParent()) {
            PSSModel m = inst.getTypeModel();
            if (m != null && m.getExecKind() != null)
                return null;
            if (inst instanceof PSSFunctionInst)
                return (PSSFunctionInst) inst;
        }
        return null;
    }

    private PSSExecKind getContextExecKind(PSSInst inst) {
        while (inst != null) {
            PSSModel m = inst.getTypeModel();
            if (m != null && m.getExecKind() != null) {
                return m.getExecKind();
            }
            if (inst instanceof PSSFunctionInst) {
                return ((PSSFunctionInst) inst).getExecKind();
            }
            inst = inst.getParent();
        }
        return null;
    }

    /**
     * The action whose definition holds a call evaluated at inst: the nearest action,
     * or, in an in-line constraint or an action initializer, the action that traverses
     * it (PSS 3.1 Sections 13.1.4 and 11.3.1.1 d)); null in a function body.
     */
    private PSSActionInst callingAction(PSSInst inst) {
        while (inst != null && !(inst instanceof PSSActionInst) && !(inst instanceof PSSFunctionInst))
            inst = inst.getParent();
        if (!(inst instanceof PSSActionInst))
            return null;
        if (PSSScope.seesTraversingAction(m_context)) {
            PSSInst outer = inst.getParent();
            while (outer != null && !(outer instanceof PSSActionInst))
                outer = outer.getParent();
            if (outer != null)
                return (PSSActionInst) outer;
        }
        return (PSSActionInst) inst;
    }

    /** the first names of a path that name an instance of the component tree */
    private static final Set<String> INSTANCE_KEYWORDS = Set.of("pss_top", "comp", "this");

    /**
     * The scope in which the initializer of a static constant is evaluated, at or
     * above inst; null when inst is not in one.
     */
    private static PSSNamespaceInst constScope(PSSInst inst) {
        for (; inst != null; inst = inst.getContainer()) {
            if (inst instanceof PSSNamespaceInst && ((PSSNamespaceInst) inst).getConstDecl() != null)
                return (PSSNamespaceInst) inst;
        }
        return null;
    }

    /**
     * PSS 3.1 Section 20.2.3 and Example 291: an aggregate literal is a constant in the
     * context of the call, and a constant of an aggregate type is passed only to a
     * parameter with the const qualifier. A constant is a static constant or a part of
     * one, and a const parameter of the calling function. A reference parameter takes no
     * aggregate, and a scalar is passed by value.
     *
     * @param arg   the argument as written
     * @param inst  the instance the argument evaluates to
     * @param param the parameter the argument is passed to
     * @param ctx   the instance where the call is evaluated
     */
    private void rejectConstantArgument(PSSExpression arg, PSSInst inst, PSSFunctionParameter param, PSSInst ctx) {
        boolean literal = arg instanceof PSSAggregateExpression || arg instanceof PSSMapExpression;
        if (param.isConst() || !(inst instanceof PSSIAggregate || literal && aggregateParameter(param)))
            return;
        String what;
        String c = inst == null ? null : inst.constOf();
        PSSInst first = arg instanceof PSSRefPathExpression ? ((PSSRefPathExpression) arg).firstInstance(ctx)
                : arg instanceof PSSMemberPathElemExpression ? ((PSSMemberPathElemExpression) arg).firstInstance(ctx)
                : null;
        PSSFunctionParameter cp = PSSConstWrite.constParameter(first);
        if (literal)
            what = "an aggregate literal";
        else if (cp != null)
            what = (arg.bareName() != null ? "" : "part of ") + "const parameter '" + cp.getID() + "' of '"
                    + ((PSSFunctionInst) first.getParent()).name() + "'";
        else if (c != null)
            what = (inst.isConstValue() ? "static const" : inst.getParent() == null ? "an element of static const"
                    : "a field of static const") + " '" + c + "'";
        else
            return;
        PSSMessage.Error("PSS 3.1 Section 20.2.3", (m_call_where == null ? "" : m_call_where)
                + "An aggregate literal or a constant of an aggregate type is passed only to a const parameter: '"
                + arg.getText() + "' is " + what + ", and parameter '" + param.getID() + "' of '" + m_id
                + "' is not const");
    }

    /** True when param takes an aggregate: one of an aggregate data type, a generic type or a generic struct. */
    private static boolean aggregateParameter(PSSFunctionParameter param) {
        if (param.isType() || param.isStruct())
            return true;
        if (!param.isPlainDataType())
            return false;
        PSSModel t = param.getDataType();
        if (t instanceof PSSDataTypeModel)
            t = ((PSSDataTypeModel) t).resolve();
        return t instanceof PSSIAggregate;
    }

    /**
     * Checks a call made while a static constant is evaluated. PSS 3.1 Section 8.2: a
     * constant expression calls pure functions with constant arguments; the purity of
     * the function the initializer names is checked, as the LRM declares it per
     * function (PSS 3.1 Section 20.2.6). A constant has no component instance to call
     * a component function on, and it is evaluated at elaboration, where no target
     * function is available (PSS 3.1 Sections 20.3.1, 19.1.2).
     */
    private void checkConstCall(PSSRun run, PSSFunctionModel fm) {
        PSSModel owner = fm.getParent();
        if (owner instanceof PSSComponentModel)
            PSSMessage.ErrorInConst("PSS 3.1 Section 8.2", "A constant expression cannot call a component function: '"
                    + run.constText() + "' calls '" + owner.getHierarchyId() + "::" + m_id
                    + "', which needs a component instance");
        if (fm.getPlatformQualifier() == PSSPlatformQualifier.target)
            PSSMessage.ErrorInConst("PSS 3.1 Section 20.3.1", "A constant expression cannot call a target function: '"
                    + run.constText() + "' calls '" + m_id
                    + "'; static const initializers are evaluated at elaboration (PSS 3.1 Section 19.1.2)");
        if (run.inConstInitializer() && !fm.isPure())
            PSSMessage.ErrorInConst("PSS 3.1 Section 8.2", "A constant expression calls only pure functions: '"
                    + run.constText() + "' calls '" + m_id + "', which is not declared pure (PSS 3.1 Section 20.2.6)");
    }

    /**
     * PSS 3.1 Section 13.4.12: pre_solve cannot access handle-type fields, inputs,
     * outputs and action handles, nor their children: they are null handles until the
     * solve is complete.
     *
     * @param ctx    the instance where the path is used
     * @param parent what the elements of the path before this one name, or null for
     *               the first element; only a path through the action itself,
     *               'this.i', reaches its handles from there
     * @param inst   what this element names
     */
    private void rejectPreSolveHandle(PSSInst ctx, PSSInst parent, PSSInst inst) {
        PSSRun run = ctx.runOrNull();
        if (run == null || !run.inPreSolve())
            return;
        PSSInst action = ctx;
        while (action != null && !(action instanceof PSSActionInst))
            action = action.getParent();
        if (parent != null && parent != action)
            return;
        String kind = null;
        if (inst instanceof PSSFlowRefInst) {
            kind = ((PSSFlowRefInst) inst).isOutput() ? "the output" : "the input";
        } else if (inst instanceof PSSActionInst) {
            if (action != null && inst.getParent() == action)
                kind = "the action handle";
        } else if (inst instanceof PSSArrayInst && !m_indexes.isEmpty() && action != null && inst.getParent() == action) {
            // an element of an array of action handles is an action handle
            PSSModel elem = ((PSSArrayInst) inst).getElementTypeModel();
            if (elem instanceof PSSDataTypeModel)
                elem = ((PSSDataTypeModel) elem).resolve();
            if (elem instanceof PSSActionModel)
                kind = "an element of the action handle array";
        }
        if (kind != null)
            PSSMessage.Error("PSS 3.1 Section 13.4.12", located("pre_solve cannot access " + kind + " '" + m_id
                    + "', a handle-type field that is null until the solve"));
    }

    /**
     * PSS 3.1 Section 11.3.1.2 f): an initializer refers only to fields of the parent
     * action that its post_solve can access. A name that resolves to a field of the
     * traversed action itself is not one (the traversed action's fields come first,
     * Section 13.1.4), and post_solve does not access the attributes of sub-actions,
     * which it runs before (Section 13.4.8).
     *
     * @param ctx  the traversed action, where the initializer is evaluated
     * @param inst what this element names
     */
    private void rejectInitializerRead(PSSInst ctx, PSSInst inst) {
        PSSInst child = ctx;
        while (child != null && !(child instanceof PSSActionInst))
            child = child.getParent();
        if (m_parent == null && child != null && inst.getParent() == child) {
            String type = child.getTypeModel() != null ? child.getTypeModel().getId() : child.getId();
            PSSMessage.Error("PSS 3.1 Section 11.3.1.2 (f)", pathLocated("An initializer refers only to fields of the"
                    + " parent action: '" + m_id + "' is a field of the traversed action '" + type
                    + "', whose fields come first (PSS 3.1 Section 13.1.4); write 'this." + m_id
                    + "' for the field of the parent"));
        }
        boolean this_action = m_parent == null && m_id.equals("this");
        boolean sub_action = inst instanceof PSSActionInst && !this_action;
        if (inst instanceof PSSArrayInst) {
            PSSModel elem = ((PSSArrayInst) inst).getElementTypeModel();
            if (elem instanceof PSSDataTypeModel)
                elem = ((PSSDataTypeModel) elem).resolve();
            sub_action = elem instanceof PSSActionModel;
        }
        if (sub_action)
            PSSMessage.Error("PSS 3.1 Section 11.3.1.2 (f)", pathLocated("An initializer refers only to fields of the"
                    + " parent action that post_solve can access, and post_solve does not access the attributes of"
                    + " sub-actions (PSS 3.1 Section 13.4.8): '" + textUpToHere() + "' is an action handle"));
    }

    /**
     * Stops when this element reads comp of an action handle, parent, that is not
     * traversed yet, or, in an in-line constraint, another field of it: PSS 3.1 Section
     * 11.3.1.1 f) chooses the component context of an action when it is traversed, so
     * before that comp has no value. An activity
     * expression reads the handle after the activity has traversed it, and the handle
     * is solved on that read (Section 13.4.8), as for its other fields. An in-line
     * constraint is evaluated at its traversal, where a sub-action it names "shall
     * have already been traversed in the activity" (Section 13.1.4, Example 142); a
     * sub-action of the traversed action itself is not such a sub-action (Example 124,
     * b2 with { my_seq.my_rep.a.x == 4; }), and its constraint binds once that
     * sub-action is traversed (Section 13.4.8), which PSSGen does not look ahead to. A
     * member constraint of the traversing action on the comp of one handle alone is
     * applied at the traversal of that handle (PSSHandleComp, Sections 13.4.5, 13.4.8);
     * one that this element still reaches, on the comps of two handles or on the comp
     * and a field of one, is reported as unsupported. Any other read comes before the
     * traversal, where Section 11.3.1.1 a) leaves the handle uninitialized.
     */
    private void rejectUntraversed(PSSInst ctx, PSSInst parent) {
        if (!(parent instanceof PSSActionInst) || parent.isTraversed())
            return;
        if (m_context == PSSScope.Context.ACTIVITY && parent.getParent() instanceof PSSActionInst
                && ((PSSActionInst) parent.getParent()).traverseRecorded((PSSActionInst) parent))
            return;
        String handle = root().writtenText(m_parent);
        if (m_context == PSSScope.Context.INLINE_CONSTRAINT && heldByTraversed(ctx, parent))
            PSSMessage.Error("UNSUPPORTED", pathLocated(PSSMessage.unsupported("in-line constraint on action handle '"
                    + handle + "' of the traversed action, which is solved before '" + handle + "' is traversed"
                    + " (PSS 3.1 Section 13.4.8)", textUpToHere())));
        if (m_context == PSSScope.Context.INLINE_CONSTRAINT)
            PSSMessage.Error("PSS 3.1 Section 13.1.4", pathLocated("A sub-action named in an in-line constraint, other"
                    + " than the one traversed, shall have already been traversed in the activity: '"
                    + textUpToHere() + "' is read before '" + handle + "' is traversed"));
        if (m_context == PSSScope.Context.MEMBER_CONSTRAINT)
            PSSMessage.Error("UNSUPPORTED", pathLocated(PSSMessage.unsupported("constraint on the comp of action handle '"
                    + handle + "' before '" + handle + "' is traversed, where its component context is chosen"
                    + " (PSS 3.1 Sections 11.3.1.1 f), 13.4.5)", textUpToHere())));
        PSSMessage.Error("PSS 3.1 Section 11.3.1.1 (a)", pathLocated("An action handle is uninitialized until it is"
                + " first traversed, where its component context is chosen (PSS 3.1 Section 11.3.1.1 f)): '"
                + textUpToHere() + "' is read before '" + handle + "' is traversed"));
    }

    /** Whether handle is held by the action that an in-line constraint evaluated in ctx constrains. */
    private static boolean heldByTraversed(PSSInst ctx, PSSInst handle) {
        PSSInst traversed = ctx;
        while (traversed != null && !(traversed instanceof PSSActionInst))
            traversed = traversed.getParent();
        for (PSSInst p = handle.getParent(); traversed != null && p != null; p = p.getParent()) {
            if (p == traversed)
                return true;
        }
        return false;
    }

    /**
     * Stops with [UNSUPPORTED] when this element, in a member constraint, reads a field
     * of handle, a sub-action handle that is not traversed yet. PSS 3.1 Section 13.4.8
     * holds such a constraint vacuously satisfied while the handle is uninitialized, and
     * binding on the handle once it is traversed; PSSGen solves the member constraints
     * of the traversing action before its activity traverses the handle, and the fields
     * of the handle are made at that traversal.
     *
     * @param handle      the instance of the handle whose field this element reads
     * @param handle_elem the element of the path that names handle, or null when the
     *                    path does not name it
     */
    private void rejectUntraversedHandleField(PSSInst handle, PSSMemberPathElemExpression handle_elem) {
        if (m_context != PSSScope.Context.MEMBER_CONSTRAINT || !(handle instanceof PSSActionInst)
                || handle.isTraversed() || handle_elem == null)
            return;
        String name = root().writtenText(handle_elem);
        PSSMessage.Error("UNSUPPORTED", pathLocated(PSSMessage.unsupported("member constraint of the traversing"
                + " action on a field of action handle '" + name + "', which is solved before '" + name
                + "' is traversed (PSS 3.1 Section 13.4.8)", textUpToHere())));
    }

    /**
     * Resolve m_id.
     *
     * @param pkg    an optional package containing m_id (m_parent != null implies
     *               pkg == null)
     * @param ctx    the context of the whole hierarchical reference path
     * @param parent the resolved instance of the partial hierarchical reference
     *               path down to the parent of this element
     * @return the resolved instance of the partial hierarchical reference path down
     *         to this element
     */
    private PSSInst getInstOne(PSSModel pkg, PSSInst ctx, PSSInst parent) {
        PSSInst inst = null;
        if (m_function_parameter_list == null) {
            if (pkg == null || m_parent != null) {
                if (m_parent != null && parent instanceof PSSFlowRefInst && !((PSSFlowRefInst) parent).isBound()
                        && parent.getParent() != ctx && parent.getTypeModel().declaresField(m_id))
                    rejectUntraversedHandleField(parent.getParent(), m_parent.m_parent);
                inst = m_parent == null ? expectedItem(null, ctx) : null;
                if (inst == null)
                    inst = m_parent == null ? ctx.findInstance(m_id, m_context, m_lexical) : parent.findInstanceUnder(m_id);
                // PSS 3.1 Section 9.1.4.1 f): the field of a component instance that stands for
                // a static constant (PSSDataDeclModel) is not reached through comp.
                if (inst != null && inst.constOf() != null && parent instanceof PSSComponentRefInst
                        && m_parent.m_id.equals("comp")
                        && inst.getParent() == ((PSSComponentRefInst) parent).getReference())
                    PSSMessage.Error("PSS 3.1 Section 9.1.4.1 f)", pathLocated("'" + textUpToHere()
                            + "' accesses the static constant '" + m_id + "' through comp; a static component"
                            + " member is not accessed through comp: write '" + inst.constOf() + "'"));
                // PSS 3.1 Section 13.4.8: an activity reads a field of a sub-action handle
                // after the activity has traversed it; the handle is solved on that read.
                if (inst == null && m_parent != null && m_context == PSSScope.Context.ACTIVITY
                        && parent instanceof PSSActionInst && !parent.isTraversed()
                        && parent.getParent() instanceof PSSActionInst
                        && ((PSSActionInst) parent.getParent()).traverseRecorded((PSSActionInst) parent))
                    inst = parent.findInstanceUnder(m_id);
            } else {
                inst = pkg.findMemberStatic(m_id, ctx.runOrNull());
            }
            if (inst != null && m_accessor != null)
                checkAccess(pkg, inst);
            if (inst == null && m_parent == null && pkg == null) {
                PSSRun run = ctx.runOrNull();
                if (run != null && run.inConstEvaluation() && INSTANCE_KEYWORDS.contains(m_id)) {
                    String fn = run.constFunction();
                    PSSMessage.ErrorInConst("PSS 3.1 Section 8.2",
                            "A constant expression reads only constants, enum items and function arguments: '"
                                    + run.constText() + "' reads '" + getText() + "'"
                                    + (fn != null ? " in '" + fn + "'" : ""));
                }
                Boolean label = PSSScope.activityLabel(ctx, m_id, m_context);
                if (label != null)
                    PSSMessage.Error("UNSUPPORTED", located(PSSMessage.unsupported(
                            label ? LABELED_TRAVERSAL_HANDLE : NAMED_SUB_ACTIVITY_REFERENCE,
                            getLowerHierarchicalID())));
                String hidden = ctx.hiddenByTraversal(m_id, m_context);
                if (hidden != null)
                    PSSMessage.Error("PSS 3.1 Section 18.3", hidden);
            }
            if (inst != null && pkg == null)
                rejectPreSolveHandle(ctx, m_parent == null ? null : parent, inst);
            if (inst != null && pkg == null && m_context == PSSScope.Context.ACTION_INITIALIZER)
                rejectInitializerRead(ctx, inst);
            if (inst == null && m_parent != null)
                rejectUid(parent);
            if (inst == null && m_parent == null && pkg == null) {
                String in_default = ctx instanceof PSSFunctionInst ? ((PSSFunctionInst) ctx).undefinedInDefault(m_id)
                        : null;
                if (in_default != null)
                    PSSMessage.Error("PSS 3.1 Section 18.3", in_default);
                String field = PSSScope.componentFieldOfCaller(ctx, m_id);
                if (field != null)
                    PSSMessage.Error("PSSMemberPathElemExpression", pathLocated(m_id + " is not defined; " + field
                            + ", which a package function names by that path (PSS 3.1 Section 18.3 c))"));
                String comp = PSSScope.componentOfStruct(ctx, m_id);
                if (comp != null)
                    PSSMessage.Error("PSSMemberPathElemExpression", pathLocated(m_id + " is not defined; a struct type"
                            + " declared in component '" + comp + "' shall not reference its non-static member '" + m_id
                            + "' (PSS 3.1 Section 9.1.4.1 g))"));
                String held = PSSScope.fieldOfHolder(ctx, m_id, m_context);
                if (held != null)
                    PSSMessage.Error("PSS 3.1 Section 18.3", located(held));
                String of_action = PSSScope.componentOfAction(ctx, m_id);
                if (of_action != null)
                    PSSMessage.Error("PSS 3.1 Section 9.1.4.1 e)", located("'" + m_id + "' is a field of component '"
                            + of_action + "'; an action shall access it as 'comp." + m_id + "'"));
            }
            // The fields of an action handle are made when it is traversed.
            if (inst == null && m_parent != null && m_context == PSSScope.Context.INLINE_CONSTRAINT
                    && parent instanceof PSSActionInst && parent.getTypeModel().declaresField(m_id))
                rejectUntraversed(ctx, parent);
            if (inst == null && m_parent != null && parent instanceof PSSActionInst
                    && parent.getTypeModel().declaresField(m_id))
                rejectUntraversedHandleField(parent, m_parent);
            if (inst == null)
                PSSMessage.Error("PSSMemberPathElemExpression", pathLocated(getUpperHierarchicalID() + " is not defined."));
            if (inst instanceof PSSComponentRefInst && m_parent != null)
                rejectUntraversed(ctx, parent);
        } else if (m_parent == null || parent instanceof PSSComponentInst || parent instanceof PSSComponentRefInst) {
            // PSS 3.1 Section 9.1.5: comp is the component instance of the action, so
            // comp.f() calls a function of that component.
            if (parent instanceof PSSComponentRefInst)
                parent = ((PSSComponentRefInst) parent).getReference();
            // m_id may refer to a user defined function under a component or a package

            // Find the function definition
            PSSInst ci = null;
            PSSModel m = null;
            if (pkg == null) {
                // Find in parent
                ci = parent.getComponentInst();
                PSSStructModel type = m_parent == null ? writtenInType() : null;
                PSSActionInst action = m_parent == null && type == null ? callingAction(parent) : null;
                if (type != null) {
                    // PSS 3.1 Section 18.3 b), c): a call in a struct or flow or resource
                    // object type names a function of that type's namespaces, wherever its
                    // instance is; such a function runs without a component instance.
                    m = type.findFunction(m_id, lexicalOr(type.lexical()));
                    ci = null;
                    if (m instanceof PSSFunctionModel && m.getParent() instanceof PSSComponentModel)
                        PSSMessage.Error("PSS 3.1 Section 9.1.4.1 g)", pathLocated("The call '" + source()
                                + "' in " + type.getStructKind() + " type '" + type.getId() + "' names the function '"
                                + m_id + "' of component '" + m.getParent().getId() + "', a non-static member, which"
                                + " a type declared in the component shall not reference"));
                } else if (action != null && action.getTypeDecl().getParent() != null) {
                    // PSS 3.1 Section 18.3 b) 5) and 20.2.1.1 d): an unqualified call in an
                    // action names a function of the action's component, called on comp.
                    m = action.getTypeDecl().getParent().findFunction(m_id, lexicalOr(action.getTypeDecl().lexical()));
                    PSSInst comp = action.findInstanceUnder("comp");
                    if (comp instanceof PSSComponentRefInst && ((PSSComponentRefInst) comp).getReference() != null)
                        ci = ((PSSComponentRefInst) comp).getReference();
                } else if (ci != null) {
                    m = ci.getTypeModel().findDeclaration(m_id, lexicalOr(ci.getTypeModel().lexical()));
                } else {
                    // PSS 3.1 Section 18.3 c): in a function of a package, which runs
                    // without a component, a call names a function of that package.
                    PSSInst f = parent;
                    while (f != null && !(f instanceof PSSFunctionInst))
                        f = f.getParent();
                    if (f != null) {
                        m = f.getTypeModel().getParent().findDeclaration(m_id, lexicalOr(f.getTypeModel().lexical()));
                    } else {
                        // PSS 3.1 Section 8.2: the initializer of a static constant may
                        // call a function of its scope or of the scopes around it.
                        PSSNamespaceInst scope = constScope(parent);
                        m = scope == null ? null : scope.getTypeModel().findFunction(m_id, lexicalOr(scope.lexicalScope()));
                    }
                }
            } else {
                // Find in package
                ci = null;
                m = pkg.findMember(m_id);
            }

            if (m instanceof PSSFunctionModel) {
                PSSFunctionModel fm = (PSSFunctionModel) m;
                PSSRun run = ctx.runOrNull();
                if (run == null && constScope(ctx) != null)
                    PSSMessage.ErrorInConst("PSS 3.1 Section 8.2",
                            "A constant expression that calls a function needs a run: '"
                                    + constScope(ctx).getConstDecl() + "' is used before the run starts");
                if (run != null && run.inConstEvaluation())
                    checkConstCall(run, fm);

                // PSS 3.1 Section 20.2.1.3: the platform of the function and the exec kind
                // of the call, which a call inside a function takes from its caller.
                PSSPlatformQualifier pq = fm.getPlatformQualifier();
                PSSExecKind k = getContextExecKind(ctx);
                if (pq != null && k != null && !pq.isAvailable(k)) {
                    PSSFunctionInst caller = contextFunction(ctx);
                    PSSMessage.Error("PSS 3.1 Section 20.2.1.3", pathLocated("The call '" + source()
                            + "' calls '" + m_id + "', a function restricted to the " + pq
                            + " platform, which shall not be called from a "
                            + (pq == PSSPlatformQualifier.target ? "solve" : "target") + " exec: exec " + k
                            + (caller == null ? "" : ", through the call of '" + caller.name() + "'")));
                }

                // Invoke the function
                List<PSSVal> actuals = new ArrayList<PSSVal>();
                List<PSSFunctionParameter> params = fm.getPrototype().getParameters();
                // PSS 3.1 Section 8.4.3: the expected type of an argument is the type of
                // its parameter.
                PSSModel[] outer_types = m_arg_types;
                PSSModel[] arg_types = new PSSModel[m_function_parameter_list.size()];
                for (int j = 0; j < arg_types.length && j < params.size(); j++)
                    arg_types[j] = params.get(j).isPlainDataType() ? params.get(j).getDataType() : null;
                m_arg_types = arg_types;
                try {
                    for (int j = 0; j < m_function_parameter_list.size(); j++) {
                        PSSExpression arg = m_function_parameter_list.get(j);
                        PSSInst arg_inst = arg.getInst(ctx);
                        if (j < params.size())
                            rejectConstantArgument(arg, arg_inst, params.get(j), ctx);
                        // PSS 3.1 Section 20.3.2
                        // Parameters of aggregate data types are passed as a handle to the instance in
                        // the caller. Updates to these parameters in the callee will modify the
                        // instances in the caller. An instance that holds values as given, such
                        // as the value returned for an array type with a named size, carries the
                        // type of the value it was given and no declared type to compare.
                        if (arg_inst instanceof PSSIAggregate) {
                            if (j < params.size() && params.get(j).isPlainDataType()
                                    && !arg_inst.holdsValuesAsGiven() && !PSSRefModel
                                    .holdsSameIntegers(params.get(j).getDataType(), arg_inst.getTypeModel()))
                                PSSMessage.Error("PSS 3.1 Section 20.3.2", (m_call_where == null ? "" : m_call_where)
                                        + "the argument '" + arg.getText() + "' of type '"
                                        + PSSRefModel.written(arg_inst.getTypeModel()) + "' is passed as a handle to"
                                        + " the parameter '" + params.get(j).getID() + "' of type '"
                                        + PSSRefModel.written(params.get(j).getDataType()) + "' of function '" + m_id
                                        + "', and a collection is not cast: declare the argument with the type of"
                                        + " the parameter");
                            actuals.add(new PSSRefVal(new PSSRefModel(arg_inst.getTypeModel()), arg_inst));
                        } else {
                            actuals.add(actual(arg, j < params.size() ? params.get(j) : null, ctx));
                        }
                    }
                } finally {
                    m_arg_types = outer_types;
                }
                // PSS 3.1 Section 18.3 c): a bare name in a function of a package resolves in
                // the package, so its invocation is no child of the calling component, whose
                // fields would hide the package's constants. The caller stays its owner, so
                // the run and the absolute paths from pss_top are found through it.
                if (!(fm.getParent() instanceof PSSComponentModel))
                    ci = null;
                PSSFunctionInst fi = fm.declInst(ci, actuals);
                if (ci == null)
                    fi.setOwner(ctx);
                fi.setWhere(m_call_where);
                fi.setArguments(m_function_parameter_list);
                fi.setExecKind(k);
                boolean recorded = run != null && run.enterFunction(m_id);
                try {
                    inst = fi.eval();
                } finally {
                    if (recorded)
                        run.leaveFunction();
                    // Release the function invocation (and its local variables) once it
                    // returns. declInst() attached fi to the calling component instance ci;
                    // without this every call accumulates on ci for the whole generation, so
                    // peak memory grows linearly with the call count. The return value m_res is
                    // a parentless copy, so it survives. Mirrors PSSExecBlock.eval() cleanup.
                    if (ci != null)
                        ci.removeInst(fi);
                }
            } else {
                PSSMessage.Error("PSS 3.1 Section 20.2.7", pathLocated("The call '" + source()
                        + "' names no function '" + m_id + "' declared where it is called"));
            }
        } else {
            // m_id may refer to a builtin method associated to var
            try {
                inst = evalMethod(ctx, parent, m_id, m_function_parameter_list);
            } catch (NoSuchMethodException e) {
                rejectMethod(parent);
                noSuchMethod(parent);
            }
        }

        boolean bitSelected = false;
        for (int k = 0; k < m_indexes.size() && inst != null; k++) {
            // PSS 3.1 Section 8.6.1: a bit-select names one bit of an integer, which no
            // further subscript selects from.
            if (bitSelected)
                PSSMessage.Error("PSS 3.1 Section 8.6.1", pathLocated("A bit-select names one bit, which has no"
                        + " element or bit to select: '" + textUpToHere(k + 1) + "'"));
            PSSInst coll = inst instanceof PSSRefInst ? ((PSSRefInst) inst).referenceOrNull() : inst;
            bitSelected = coll instanceof PSSIntInst && !(coll instanceof PSSEnumInst);
            inst = applyIndex(ctx, inst, k);
        }

        // For a PSSComponentInst, its value is a reference to itself.
        // A reference that refers to no entity (PSS 3.1 Section 7.10.1 c)) is kept at the end
        // of the path, where its value is null; no member is accessed through it. A
        // component reference variable is kept at the end of the path as well: an
        // assignment to it makes it refer to another entity (PSS 3.1 Section 8.3).
        boolean keep = m_child == null && (s_declared || inst instanceof PSSEntityRefInst);
        if (inst instanceof PSSRefInst && !(inst instanceof PSSComponentRefInst) && !keep) {
            PSSRefVal ref = ((PSSRefInst) inst).toVal();
            if (PSSRefVal.isNull(ref) && m_child != null)
                PSSMessage.Error("PSS 3.1 Section 7.10.1", pathLocated("'" + textUpToHere() + "' is null, a reference "
                        + "that refers to no entity; no member is accessed through it: '" + root().writtenText(null) + "'"));
            if (ref.getInst() != null || m_child != null)
                inst = ref.getInst();
        }

        if (m_slice != null && inst != null)
            rejectSlice(inst);

        return inst;
    }

    /**
     * The element or bit that subscript k of this element selects from inst, what the
     * subscripts before it select (PSS 3.1 Sections 8.6.1, 8.6.2 and 7.9.4). Only the last
     * subscript of the left-hand side of an assignment adds a key to a map.
     */
    private PSSInst applyIndex(PSSInst ctx, PSSInst inst, int k) {
        boolean addsKey = m_adds_key && k == m_indexes.size() - 1;
        PSSVal key = subscript(ctx, k);
        PSSInst map = inst instanceof PSSRefInst ? ((PSSRefInst) inst).referenceOrNull() : inst;
        PSSPathReads.creating(map);
        // A store that adds a key to a const parameter is reported as a write to the
        // parameter, also when the argument is a static constant.
        if (map instanceof PSSMapInst && map.constOf() != null && !((PSSMapInst) map).holds(key)
                && !(addsKey && PSSConstWrite.inConstParameterBody(ctx)
                        && PSSConstWrite.constParameter(root().firstInstance(ctx)) != null))
            PSSConstWrite.missingKey(map, textUpToHere(k + 1), ctx);
        // PSS 3.1 Section 7.9.4: only the index on the left-hand side of an assignment
        // adds a key; any other use of a key the map does not hold is illegal. In a
        // constraint the key may follow from the values the solver has drawn, so
        // there the draw fails, as for an element past the end of a rand list below.
        if (map instanceof PSSMapInst && !addsKey && ((PSSMapInst) map).lacks(key)) {
            String msg = pathLocated("A key that a map does not hold references no element: '" + textUpToHere(k + 1)
                    + "' with the key "
                    + (key instanceof PSSStringVal ? "\"" + key.getText() + "\"" : key.getText()));
            if (inConstraint())
                throw PSSException.failedDraw("PSS 3.1 Section 7.9.4", msg, System.currentTimeMillis());
            PSSMessage.Error("PSS 3.1 Section 7.9.4", msg);
        }
        // PSS 3.1 Section 13.4.2: a rand list keeps its size while it is randomized,
        // so a constraint on an element past its end can never hold. Whether the
        // index is past the end may follow from the values the solver has drawn, so
        // the draw fails and the solver draws again; when no draw puts the element
        // in range, the solver reports this error (PSSSolver.drawPropagated).
        if (map instanceof PSSListInst && ((PSSListInst) map).isRandomized() && inConstraint()
                && key instanceof PSSIntVal) {
            int n = ((PSSListInst) map).elements().size();
            int at = key.toInt();
            if (at < 0 || at >= n) {
                String msg = pathLocated("Rand list '"
                        + collectionText(k) + "' has " + n
                        + " elements when it is randomized, so the constrained element does not exist: '"
                        + textUpToHere(k + 1) + "'");
                throw PSSException.failedDraw("PSS 3.1 Section 13.4.2", msg, System.currentTimeMillis());
            }
        }
        // PSS 3.1 Section 8.6.1: a bit-select names a bit of the field. In a constraint
        // the index may follow from the values the solver has drawn, so there the draw
        // fails, as for the map key above.
        if (map instanceof PSSIntInst && !(map instanceof PSSEnumInst)) {
            // The index is a bit position: one whose value is no integer, such as a
            // Boolean or a string, is an error, which no draw changes.
            if (!(key instanceof PSSIntVal))
                PSSMessage.Error("PSS 3.1 Section 8.6.1", pathLocated("The index '" + writtenText(m_indexes.get(k))
                        + "' of the bit-select '" + textUpToHere(k + 1) + "' is not an integer"));
            int width = ((PSSIntInst) map).getWidth();
            BigInteger bit = key.toBigInteger();
            if (bit.signum() < 0 || bit.compareTo(BigInteger.valueOf(width)) >= 0) {
                String msg = pathLocated("A bit-select accesses an out-of-bounds bit index: '" + textUpToHere(k + 1)
                        + "' with the index " + bit + "; the field has the bits 0 to " + (width - 1));
                if (inConstraint())
                    throw PSSException.failedDraw("PSS 3.1 Section 8.6.1", msg, System.currentTimeMillis());
                PSSMessage.Error("PSS 3.1 Section 8.6.1", msg);
            }
        }
        // PSS 3.1 Section 8.6.2: the index of an array or a list is between 0 and its
        // size - 1. In a constraint an index that reads a random field may follow from
        // the values the solver has drawn, so the draw fails, as for the map key above;
        // another index past the end is past it in every draw.
        if ((map instanceof PSSArrayInst || map instanceof PSSListInst) && key instanceof PSSIntVal) {
            int n = map instanceof PSSArrayInst ? ((PSSArrayInst) map).elements().size()
                    : ((PSSListInst) map).elements().size();
            BigInteger at = key.toBigInteger();
            if (at.signum() < 0 || at.compareTo(BigInteger.valueOf(n)) >= 0) {
                String msg = pathLocated("An index selects no element: '" + textUpToHere(k + 1) + "' with the index "
                        + at + "; " + (map instanceof PSSArrayInst ? "the array '" : "the list '")
                        + collectionText(k) + "' has " + n
                        + (n == 1 ? " element" : " elements"));
                if (inConstraint() && readsRandom(ctx, k))
                    throw PSSException.failedDraw("PSS 3.1 Section 8.6.2", msg, System.currentTimeMillis());
                PSSMessage.Error("PSS 3.1 Section 8.6.2", msg);
            }
        }
        return inst.indexOf(key);
    }

    /**
     * The collection that subscript k of this element selects from, as written: the path
     * up to this element's name for the first subscript, e.g. "a.l", and up to the
     * subscript before k for a later one, e.g. "a.ll[1]".
     */
    private String collectionText(int k) {
        if (k > 0)
            return textUpToHere(k);
        return (m_parent == null ? "" : root().writtenText(m_parent) + ".") + m_id;
    }

    /**
     * Whether subscript k of this element, or a subscript before it, which selects the
     * collection that subscript k selects from, may read a random field: its evaluation
     * sees a random scalar field (PSSPathReads.evalObserved), or it has a node that
     * PSSPathReads.closed does not know, whose reads are not all seen.
     */
    private boolean readsRandom(PSSInst ctx, int k) {
        for (int j = 0; j <= k; j++) {
            if (PSSPathReads.readsRandom(m_indexes.get(j), ctx))
                return true;
        }
        return false;
    }

    /** The first element of the path this element is in. */
    private PSSMemberPathElemExpression root() {
        PSSMemberPathElemExpression e = this;
        while (e.m_parent != null)
            e = e.m_parent;
        return e;
    }

    /** The path as written from its first element down to this one, e.g. "a.m[k]". */
    private String textUpToHere() {
        return root().writtenText(this);
    }

    /**
     * The path as written from its first element down to this one with the first n
     * subscripts of this one, e.g. "a.ll[1]" for n = 1 of "a.ll[1][2]".
     */
    private String textUpToHere(int n) {
        return root().writtenText(this, n);
    }

    /**
     * The path as written from this element down to last, or to its end when last is
     * null, with string literals in quotes.
     */
    String writtenText(PSSMemberPathElemExpression last) {
        return writtenText(last, Integer.MAX_VALUE);
    }

    /** writtenText(last), with only the first n subscripts of last. */
    private String writtenText(PSSMemberPathElemExpression last, int n) {
        StringBuilder sb = new StringBuilder();
        for (PSSMemberPathElemExpression e = this; e != null; e = e.m_child) {
            if (sb.length() > 0)
                sb.append(".");
            sb.append(e.m_id);
            if (e.m_function_parameter_list != null)
                sb.append("(").append(e.m_function_parameter_list.stream().map(PSSExpression::writtenText)
                        .collect(Collectors.joining(", "))).append(")");
            int shown = e == last ? Math.min(n, e.m_indexes.size()) : e.m_indexes.size();
            for (int k = 0; k < shown; k++)
                sb.append("[").append(writtenText(e.m_indexes.get(k))).append("]");
            if (e == last)
                break;
        }
        return sb.toString();
    }

    /**
     * The instance the first name of this path names where it is used, without
     * following a reference; null when the path starts with a call or a package
     * qualifies it.
     *
     * @param ctx the instance where the path is used
     */
    public PSSInst firstInstance(PSSInst ctx) {
        PSSMemberPathElemExpression r = root();
        if (r.m_function_parameter_list != null || r.m_qualified || r.m_pkg_qualified)
            return null;
        PSSInst item = r.expectedItem(null, ctx);
        return item != null ? item : ctx.findInstance(r.m_id, r.m_context, r.m_lexical);
    }

	@Override
	public ArrayList<PSSInst> getInsts(PSSInst var) {
		var ret = new ArrayList<PSSInst>();
		ret.add(getInst(var));
		return ret;
	}

    /** True while declaredInst resolves a path: its last element is not dereferenced. */
    private static boolean s_declared;

    /**
     * The instance that the path x names, where the path ends in a reference such as a
     * parameter of a reference type: the reference itself, not the entity it refers to,
     * which is absent when the reference is null. Any other expression gives its
     * getInst.
     *
     * @param x   the expression
     * @param var the containing instance
     * @return the instance x names
     */
    public static PSSInst declaredInst(PSSExpression x, PSSInst var) {
        boolean outer = s_declared;
        s_declared = true;
        try {
            return x.getInst(var);
        } finally {
            s_declared = outer;
        }
    }

    /**
     * Resolve the whole hierarchical reference path.
     *
     * @param pkg    an optional package containing m_id (m_parent != null implies
     *               pkg == null)
     * @param ctx    the context of the whole hierarchical reference path
     * @param parent the resolved instance of the partial hierarchical reference
     *               path down to the parent of this element
     * @return the resolved instance of the whole hierarchical reference path
     */
    private PSSInst getInst(PSSModel pkg, PSSInst ctx, PSSInst parent) {
        // resolve m_id
        PSSInst inst = getInstOne(pkg, ctx, parent);
        PSSPathReads.seen(inst);

        // resolve descendants
        if (m_child != null)
            inst = m_child.getInst(null, ctx, inst);

        return inst;
    }

    /**
     * Resolve the whole hierarchical reference path.
     *
     * @param pkg an optional package containing m_id (m_parent != null implies
     *            pkg == null)
     * @param var the containing instance
     * @return the resolved instance of the whole hierarchical reference path
     */
    public PSSInst getInst(PSSModel pkg, PSSInst var) {
        if (m_parent != null)
            PSSMessage.Error("PSSMemberPathElemExpression",
                    "Cannot evaluate a partial member path reference: " + getLowerHierarchicalID());
        return getInst(pkg, var, var);
    }

    @Override
    public PSSInst getInst(PSSInst var) {
        if (m_parent != null)
            PSSMessage.Fatal(getClass().getName()
                    + "::Cannot get the instance of a partial member path reference using getInst(PSSInst).");
        return getInst(null, var, var);
    }

    /**
     * Evaluates the whole reference path starting with this expression.
     *
     * @param pkg an optional package containing the first element in the reference
     *            path
     * @param var the parent of this expression
     * @return the evaluation result
     */
    public PSSVal eval(PSSModel pkg, PSSInst var) {
        if (m_parent != null)
            PSSMessage.Error("PSSMemberPathElemExpression",
                    "Cannot evaluate a partial member path reference: " + getLowerHierarchicalID());

        PSSInst inst = getInst(pkg, var, var);
        PSSVal res = inst == null ? null : inst.toVal();

        if (!(inst instanceof PSSComponentRefInst || inst instanceof PSSComponentInst
                || inst instanceof PSSEntityRefInst)) {
            res = PSSRefVal.deref(res);
        }

        return res;
    }

    @Override
    public PSSVal eval(PSSInst var) {
        return eval(null, var);
    }

    /** The subscripts of this element, in the order they apply; empty when it has none. */
    List<PSSExpression> indexes() {
        return m_indexes;
    }

    /** True when this element is a slice '[a..b]'. */
    boolean sliced() {
        return m_slice != null;
    }

    @Override
    public String bareName() {
        return m_parent == null && m_child == null && m_indexes.isEmpty() && m_function_parameter_list == null ? m_id : null;
    }

    /** True when no element of the path from this one down calls a method or function. */
    boolean isCallFree() {
        for (PSSMemberPathElemExpression e = this; e != null; e = e.m_child) {
            if (e.m_function_parameter_list != null)
                return false;
        }
        return true;
    }

    /** whether the path from this element down ends in comp, without an index or a call */
    private transient Boolean m_ends_in_comp;

    /**
     * True when the path from this element down ends in the name comp and has no index
     * or call: the form of a read of the built-in field comp of an action. The test is
     * on the text only and is computed once.
     */
    boolean endsInComp() {
        if (m_ends_in_comp == null) {
            PSSMemberPathElemExpression last = this;
            while (last.m_child != null)
                last = last.m_child;
            m_ends_in_comp = isPlainPath() && last.m_id.equals("comp");
        }
        return m_ends_in_comp;
    }

    @Override
    public PSSComponentRefInst compOperand(PSSInst var) {
        if (m_parent != null || !endsInComp())
            return null;
        PSSInst inst = getInst(var);
        return inst instanceof PSSComponentRefInst && inst.getParent() instanceof PSSActionInst
                ? (PSSComponentRefInst) inst : null;
    }

    @Override
    public String where() {
        String w = root().m_where;
        return w == null ? "" : w;
    }

    /** True when no element of the path from this one down has an index or a call. */
    boolean isPlainPath() {
        for (PSSMemberPathElemExpression e = this; e != null; e = e.m_child) {
            if (!e.m_indexes.isEmpty() || e.m_function_parameter_list != null)
                return false;
        }
        return true;
    }

    /**
     * True when the path from this element down names the same instance whatever a solver
     * draws: no element is a call, and no index reads a variable.
     *
     * @param scope      the instance the path is used in
     * @param isVariable the fields the solver draws
     */
    public boolean namesOneInstance(PSSInst scope, Predicate<PSSInst> isVariable) {
        for (PSSMemberPathElemExpression e = this; e != null; e = e.m_child) {
            if (e.m_function_parameter_list != null)
                return false;
            for (PSSExpression i : e.m_indexes) {
                PSSLinear index = PSSLinear.of(i, scope, isVariable);
                if (index == null || !index.terms().isEmpty())
                    return false;
            }
        }
        return true;
    }

    @Override
    public String getText() {
        StringBuffer sb = new StringBuffer();
        sb.append(m_id);
        if (m_function_parameter_list != null) {
            sb.append("(");
            List<String> strs = new ArrayList<String>();
            for (PSSExpression e : m_function_parameter_list) {
                strs.add(e.getText());
            }
            sb.append(String.join(", ", strs));
            sb.append(")");
        }
        for (PSSExpression i : m_indexes)
            sb.append("[" + i.getText() + "]");
        if (m_child != null)
            sb.append("." + m_child.getText());

        return sb.toString();
    }

    @Override
    public String toString() {
        return getText();
    }

	/** The number of subscripts of this element. */
	public final int indexCount() {
		return m_indexes.size();
	}

	/** The last subscript of this element, or null when it has none. */
	public final PSSExpression lastIndex() {
		return m_indexes.isEmpty() ? null : m_indexes.get(m_indexes.size() - 1);
	}

	/** Removes the last subscript of this element, which a foreach takes as its index identifier. */
	public final void dropLastIndex() {
		m_indexes.remove(m_indexes.size() - 1);
	}

    /**
     * PSS 3.1 Table 21: the declared type of the path from this element, the first one
     * (see declaredType); NONE for an element after the first.
     */
    @Override
    public PSSExprType selfType(PSSInst scope) {
        return m_parent != null ? PSSExprType.NONE : PSSExprType.forModel(declaredType(null, scope));
    }

    /** The value of the path converted to p as an operand of its declared type. */
    @Override
    public PSSVal evalAt(PSSInst scope, PSSExprType p) {
        return PSSTyped.convert(eval(scope), selfType(scope), p);
    }

    @Override
    PSSModel declaredType(PSSInst scope) {
        return declaredType(null, scope);
    }

    @Override
    PSSModel expectedType(PSSInst scope) {
        return declaredType(null, scope, true);
    }

    /**
     * The declared type of the value of the path from this element, the first one, found
     * through the declarations. The first name is looked up where the path is written, as
     * eval looks it up, with the static constants unevaluated
     * (PSSStaticConstInst.unevaluated), and gives the declared type of the instance it
     * names (PSSDeclaredTypes.of); a call gives the return type of the function that eval
     * would call (PSSDeclaredTypes.returnType). Each later element is a field, a component
     * function or a built-in method of the type of the element before it, and a subscript
     * gives the element type of a list or array, the value type of a map, or bit for an
     * integer. No subscript, argument or call is evaluated, a reference is only looked at
     * to see whether what it refers to holds values of its type (PSSDeclaredTypes.of),
     * and no instance is created.
     *
     * @param pkg the package that qualifies the path, or null
     * @param ctx the instance where the path is used, or null
     * @return the type, a named type resolved and a reference type taken as the type it
     *         refers to; null for an element after the first, for a ctx that is null or
     *         a reference, for a path with a slice, when a type is not found, and when
     *         the lookup raises an error
     */
    PSSModel declaredType(PSSModel pkg, PSSInst ctx) {
        return declaredType(pkg, ctx, false);
    }

    /**
     * As declaredType(pkg, ctx); with expected, the expected type the path gives another
     * operand (PSS 3.1 Section 8.4.3), where the first name also has the enum type of an
     * enum field or item it names (PSSDeclaredTypes.expected), a call, also of a function
     * of a component, the declared return type of its function
     * (PSSDeclaredTypes.expectedReturnType), and a built-in method of a
     * collection that returns a collection its type (PSSDeclaredTypes.collection). The
     * constraints of a flow or resource object type are evaluated with the reference to
     * the object as ctx: a first name is then looked up in the instance the reference
     * refers to, as findInstance looks it up there, and a function that a call as the
     * first element names is found from the reference, as getInstOne finds it.
     */
    PSSModel declaredType(PSSModel pkg, PSSInst ctx, boolean expected) {
        boolean ref = ctx instanceof PSSRefInst || ctx instanceof PSSFlowRefInst;
        if (m_parent != null || ctx == null || ref && !expected)
            return null;
        PSSInst at = !ref || m_function_parameter_list != null ? ctx
                : ctx instanceof PSSFlowRefInst ? ((PSSFlowRefInst) ctx).getVar()
                : ((PSSRefInst) ctx).referenceOrNull();
        if (at == null)
            return null;
        return PSSDeclaredTypes.lookup(() -> declaredPath(pkg, at, null, expected));
    }

    /** The walk of declaredType, from this element down to last, or to the end for null. */
    private PSSModel declaredPath(PSSModel pkg, PSSInst ctx, PSSMemberPathElemExpression last) {
        return declaredPath(pkg, ctx, last, false);
    }

    /** As declaredPath(pkg, ctx, last); with expected, as declaredType(pkg, ctx, true). */
    private PSSModel declaredPath(PSSModel pkg, PSSInst ctx, PSSMemberPathElemExpression last, boolean expected) {
        PSSModel t;
        if (m_function_parameter_list == null) {
            PSSInst first = pkg == null ? expectedItem(null, ctx) : null;
            if (first == null)
                first = pkg == null ? ctx.findInstance(m_id, m_context, m_lexical) : pkg.findMemberStatic(m_id, ctx.runOrNull());
            t = expected ? PSSDeclaredTypes.expected(first) : PSSDeclaredTypes.of(first);
        } else {
            PSSModel f = declaredFunction(pkg, ctx);
            t = expected ? PSSDeclaredTypes.expectedReturnType(f) : PSSDeclaredTypes.returnType(f);
        }
        for (PSSMemberPathElemExpression e = this; ; e = e.m_child) {
            t = PSSDeclaredTypes.declared(t);
            if (t == null || e.m_slice != null)
                return null;
            for (int k = 0; k < e.m_indexes.size() && t != null; k++)
                t = PSSDeclaredTypes.declared(PSSDeclaredTypes.indexed(t));
            if (t == null || e.m_child == null || e == last)
                return t;
            PSSModel owner = t;
            t = e.m_child.memberType(owner);
            if (t == null && expected && e.m_child.m_function_parameter_list != null)
                t = owner instanceof PSSComponentModel
                        ? PSSDeclaredTypes.expectedReturnType(owner.findDeclaration(e.m_child.m_id))
                        : PSSDeclaredTypes.collection(owner, e.m_child.m_id);
        }
    }

    /**
     * The function that a call as the first element names, found as getInstOne finds it:
     * in the package pkg; else in the component of the calling action, in the component
     * of ctx, in the package of the enclosing function, or in the scope of the static
     * constant being evaluated.
     */
    private PSSModel declaredFunction(PSSModel pkg, PSSInst ctx) {
        if (pkg != null)
            return searched(pkg, Search.MEMBER, null);
        PSSStructModel type = writtenInType();
        if (type != null)
            return searched(type, Search.FUNCTION, lexicalOr(type.lexical()));
        PSSActionInst action = callingAction(ctx);
        PSSModel action_type = action == null ? null : action.getTypeDecl();
        if (action_type != null && action_type.getParent() != null)
            return searched(action_type.getParent(), Search.FUNCTION, lexicalOr(action_type.lexical()));
        PSSInst ci = ctx.getComponentInst();
        if (ci != null)
            return ci.getTypeModel() == null ? null
                    : searched(ci.getTypeModel(), Search.DECLARATION, lexicalOr(ci.getTypeModel().lexical()));
        PSSInst f = ctx;
        while (f != null && !(f instanceof PSSFunctionInst))
            f = f.getParent();
        if (f != null)
            return f.getTypeModel() == null || f.getTypeModel().getParent() == null ? null
                    : searched(f.getTypeModel().getParent(), Search.DECLARATION, lexicalOr(f.getTypeModel().lexical()));
        PSSNamespaceInst scope = constScope(ctx);
        return scope == null || scope.getTypeModel() == null ? null
                : searched(scope.getTypeModel(), Search.FUNCTION, lexicalOr(scope.lexicalScope()));
    }

    /**
     * True for the first element of a call that a package qualifies, as in p::f(), whose
     * function the elements after it do not see (see receiverType). It is set with the
     * package of the call and is not part of the model.
     */
    private transient boolean m_qualified;

    /**
     * The last lookup of the function that this element, a call as the first element,
     * names (see declaredFunction), and the last type of this element as a member (see
     * memberType). Each is one entry, valid for its key only: a lookup with another key
     * replaces it, so an element read for two owners (an inherited member, a function
     * called on two receivers) gives the answer of each. The answers depend on the
     * declarations only, which do not change while expressions are evaluated. An entry
     * is an immutable object written by one assignment, and a reader takes the answer
     * only from an entry whose key matches its own, so whichever entry a reader sees, it
     * gets the answer for its key or looks it up again. They are not part of the model.
     */
    private transient Lookup m_function_lookup;
    private transient Lookup m_member_lookup;

    /** How searched looks m_id up in a model. */
    private enum Search {
        /** PSSModel.findFunction */
        FUNCTION,
        /** PSSModel.findDeclaration */
        DECLARATION,
        /** PSSModel.findMember: a name qualified by the model */
        MEMBER
    }

    /** An entry of m_function_lookup or m_member_lookup: the key and the answer. */
    private static final class Lookup {
        final PSSModel key;
        final Search search;
        final PSSLexicalScope lexical;
        final PSSModel answer;

        Lookup(PSSModel key, Search search, PSSLexicalScope lexical, PSSModel answer) {
            this.key = key;
            this.search = search;
            this.lexical = lexical;
            this.answer = answer;
        }
    }

    /**
     * The function named m_id that declaredFunction finds in the model m, written in the
     * lexical scope lex, as search says (see m_function_lookup).
     */
    private PSSModel searched(PSSModel m, Search search, PSSLexicalScope lex) {
        Lookup last = m_function_lookup;
        if (last != null && last.key == m && last.search == search && last.lexical == lex)
            return last.answer;
        PSSModel answer = search == Search.FUNCTION ? m.findFunction(m_id, lex)
                : search == Search.DECLARATION ? m.findDeclaration(m_id, lex) : m.findMember(m_id);
        m_function_lookup = new Lookup(m, search, lex, answer);
        return answer;
    }

    /**
     * The type of this element, an element after the first, of a value of type owner: a
     * field of owner; for a call, a function of owner when owner is a component type,
     * else a built-in method (PSSDeclaredTypes.builtin). See m_member_lookup.
     */
    private PSSModel memberType(PSSModel owner) {
        Lookup last = m_member_lookup;
        if (last != null && last.key == owner)
            return last.answer;
        PSSModel answer;
        if (m_function_parameter_list == null)
            answer = owner.fieldType(m_id);
        else if (owner instanceof PSSComponentModel)
            answer = PSSDeclaredTypes.returnType(owner.findDeclaration(m_id));
        else
            answer = PSSDeclaredTypes.builtin(owner, m_id);
        m_member_lookup = new Lookup(owner, Search.DECLARATION, null, answer);
        return answer;
    }

    /*
     * The arguments, actuals and subscripts of a path. PSS 3.1 Section 8.7 applies in any
     * context, but constraints are solved over unbounded integers (docs/SUPPORT.md), so
     * in a constraint each is evaluated as eval evaluates it; elsewhere by PSS 3.1 Section
     * 8.7.
     */

    /**
     * The arguments of the built-in method name, this element: outside a constraint, each
     * as the source of an assignment to its parameter type in the declared type of the
     * receiver (PSSTyped.methodArguments, receiverType).
     */
    private List<PSSVal> arguments(PSSInst ctx, String name, List<PSSExpression> args) {
        if (inConstraint())
            return args.stream().map(a -> a.eval(ctx)).collect(Collectors.toList());
        if (args.isEmpty())
            return new ArrayList<PSSVal>();
        return PSSTyped.methodArguments(receiverType(ctx), name, args, ctx);
    }

    /**
     * The declared type of the receiver of this element, a call after the first element:
     * the type that declaredType gives the path from the first element down to the
     * element before this one, so null where that path has no type (PSSDeclaredTypes.of,
     * returnType), as for the target of an assignment to an element of the receiver.
     * Null too after a call that a package qualifies: the function is found in the
     * package, which is known only to the call (PSSFunctionCallExpression).
     */
    private PSSModel receiverType(PSSInst ctx) {
        PSSMemberPathElemExpression r = root();
        if (m_parent == null || r.m_qualified || ctx == null || ctx instanceof PSSRefInst
                || ctx instanceof PSSFlowRefInst)
            return null;
        return PSSDeclaredTypes.lookup(() -> r.declaredPath(null, ctx, m_parent));
    }

    /** Marks this element, the first one, as the call that a package qualifies. */
    void setQualified() {
        m_qualified = true;
    }

    /**
     * True for the first element of a path that a package qualifies, as in p::K.x, whose
     * first name is no local name. It is set with the qualifier and is not part of the
     * model.
     */
    private transient boolean m_pkg_qualified;

    /** Marks the first element of this path as the first name of a path that a package qualifies. */
    void setPackageQualified() {
        root().m_pkg_qualified = true;
    }

    /**
     * An actual argument of a user function whose parameter is param (null for an
     * argument without one): outside a constraint, as PSSTyped.argument types it.
     */
    private PSSVal actual(PSSExpression arg, PSSFunctionParameter param, PSSInst ctx) {
        if (inConstraint())
            return arg.eval(ctx);
        return PSSTyped.argument(arg, param, ctx);
    }

    /**
     * Subscript k of this element: outside a constraint, a self-determined expression
     * (PSS 3.1 Section 8.7.1; a subscript is no assignment-like context of Table 23).
     */
    private PSSVal subscript(PSSInst ctx, int k) {
        PSSExpression index = m_indexes.get(k);
        if (inConstraint())
            return index.eval(ctx);
        return PSSTyped.value(index, ctx);
    }

    /**
     * The value eval of a path gives, taken from inst, the instance the path resolves to,
     * so that the path is not resolved again: the value of inst, a reference other than
     * a component reference (comp or a component reference variable) followed, as eval
     * follows it.
     *
     * @param inst the instance, or null
     * @return the value, or null for a null inst
     */
    static PSSVal valueOf(PSSInst inst) {
        PSSVal res = inst == null ? null : inst.toVal();
        if (!(inst instanceof PSSComponentRefInst || inst instanceof PSSComponentInst
                || inst instanceof PSSEntityRefInst))
            res = PSSRefVal.deref(res);
        return res;
    }
}
