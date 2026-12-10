package pssgen.inst;

import java.util.Collections;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.Map;
import java.util.Set;

import pssgen.model.PSSActionModel;
import pssgen.model.PSSComponentModel;
import pssgen.model.PSSLexicalScope;
import pssgen.model.PSSModel;
import pssgen.model.PSSStructModel;
import pssgen.util.PSSMessage;
import pssgen.util.PSSRun;

/**
 * Name resolution: what the first token of a path such as {@code a.b.c} names,
 * seen from an instance, in a given context.
 * <p>
 * The lookup is a walk up the instance tree from the instance where the name is
 * used. Each part of that walk is a {@link Step}; {@link #policy(Context)} says
 * which steps apply where a name is used. The walk itself is the same in every
 * context: the policy only switches steps on and off.
 */
public final class PSSScope {

	/** Where a name is used; the caller of {@link #resolve} says which. */
	public enum Context {
		/** a constraint declared in an action, struct or component */
		MEMBER_CONSTRAINT,
		/** an inline {@code with} constraint of a traversal */
		INLINE_CONSTRAINT,
		/** an expression of an activity statement */
		ACTIVITY,
		/** a statement of an exec block */
		EXEC_BLOCK,
		/** a {@code {{...}}} reference of a target template */
		TEMPLATE,
		/** a statement of a function body */
		FUNCTION_BODY,
		/**
		 * a field initializer, the domain of an integer type outside a procedural block
		 * (in one, the domain takes the context of the block), an array size, an enum
		 * item value or a parameter default
		 */
		DECLARATION,
		/** a foreach looking up the iterator and index variables it declared */
		ITERATOR,
		/** a bind statement or action inference looking up a flow-object reference */
		FLOW_REF,
		/** a traversal of a named action handle looking up the handle */
		TRAVERSAL_HANDLE,
		/** the duplicate-declaration check of a procedural data declaration */
		LOCAL_REDECLARATION,
		/**
		 * the right side of an action initializer and the indexes of its left side: names
		 * resolve as in an in-line constraint (PSS 3.1 Sections 11.3.1.1 d) and 13.1.4),
		 * but the expression is evaluated as the right side of an assignment
		 */
		ACTION_INITIALIZER,
		/**
		 * the left side of an action initializer: a field of the traversed action only
		 * (PSS 3.1 Section 11.3.1.2 d))
		 */
		ACTION_INIT_TARGET,
	}

	/** One part of the walk. */
	public enum Step {
		/**
		 * a first token {@code this}: the nearest action, or in a struct or flow or
		 * resource object type the instance of that type (PSS 3.1 Section 18.3 b))
		 */
		KEYWORD_THIS,
		/**
		 * with {@link #KEYWORD_THIS}: the action that traverses the nearest action, else
		 * that action
		 */
		THIS_TRAVERSING_ACTION,
		/**
		 * a first token {@code comp}: the {@code comp} child of the nearest action; an
		 * error in a struct or flow or resource object type (PSS 3.1 Section 9.1.4.1 g))
		 */
		KEYWORD_COMP,
		/**
		 * a first token {@code pss_top} that names no field or local: the nearest instance
		 * named pss_top
		 */
		KEYWORD_PSS_TOP,
		/**
		 * the children of each instance from the start up to the nearest action, and of
		 * that action; the walk ends at an instance of a struct or flow or resource object
		 * type, after its children, unless {@link #HOLDING_INSTANCE} applies
		 */
		ENCLOSING_SCOPES,
		/** end the walk after the first instance that opens a scope ({@link PSSIScope}) */
		STOP_AT_LOCAL_SCOPE,
		/**
		 * from an action that another action traverses, go on to the traversing action,
		 * once: PSS 3.1 Section 13.1.4 names "the containing action", not the actions
		 * that traverse it in turn
		 */
		TRAVERSING_ACTION,
		/**
		 * from a component, go on above its outermost enclosing component, past the
		 * components in between
		 */
		ENCLOSING_COMPONENT,
		/**
		 * from a struct or flow or resource object, go on to the instance that holds it;
		 * no context has it, as a name in such a type resolves in the type (PSS 3.1
		 * Section 18.3 b)), and only the explanation of a name the holder declares
		 * walks it (see {@link PSSScope#fieldOfHolder})
		 */
		HOLDING_INSTANCE,
		/** the tokens after the first, each a child of the instance before it */
		REST_OF_PATH,
		/**
		 * when nothing is found, the whole path as a static instance or an enum item of
		 * the type models from the start's type up
		 */
		STATIC_ITEMS,
	}

	private static final Map<Context, Set<Step>> POLICY = new EnumMap<Context, Set<Step>>(Context.class);

	static {
		Set<Step> all = EnumSet.complementOf(EnumSet.of(Step.STOP_AT_LOCAL_SCOPE, Step.THIS_TRAVERSING_ACTION,
				Step.HOLDING_INSTANCE));
		for (Context c : Context.values())
			POLICY.put(c, Collections.unmodifiableSet(EnumSet.copyOf(all)));
		// PSS 3.1 Section 13.1.4: in an in-line constraint, this is the action that
		// contains the traversal; elsewhere it is the action whose definition holds it.
		Set<Step> inline = EnumSet.copyOf(all);
		inline.add(Step.THIS_TRAVERSING_ACTION);
		POLICY.put(Context.INLINE_CONSTRAINT, Collections.unmodifiableSet(inline));
		POLICY.put(Context.ACTION_INITIALIZER, Collections.unmodifiableSet(EnumSet.copyOf(inline)));
		// PSS 3.1 Section 11.3.1.2 d): the left side names an attribute of the traversed
		// action, so the walk ends at that action and no keyword applies.
		POLICY.put(Context.ACTION_INIT_TARGET, Collections.unmodifiableSet(EnumSet.of(Step.ENCLOSING_SCOPES, Step.REST_OF_PATH)));
		// PSS 3.1 Section 18.3 b): a name used in the definition of a type resolves in
		// that type, its super-types, its enclosing types and packages. The action that
		// traverses an action is none of them; only an in-line constraint of the
		// traversal also sees the traversing action (PSS 3.1 Section 13.1.4).
		Set<Step> own_type = EnumSet.copyOf(all);
		own_type.remove(Step.TRAVERSING_ACTION);
		for (Context c : EnumSet.of(Context.MEMBER_CONSTRAINT, Context.ACTIVITY, Context.EXEC_BLOCK,
				Context.TEMPLATE, Context.FUNCTION_BODY, Context.DECLARATION, Context.TRAVERSAL_HANDLE))
			POLICY.put(c, Collections.unmodifiableSet(EnumSet.copyOf(own_type)));
		// PSS 3.1 Section 20.7.1: a block is a nested scope, so a local may hide a field
		// of an enclosing type or an enum item; only the block's own names are checked.
		POLICY.put(Context.LOCAL_REDECLARATION,
			Collections.unmodifiableSet(EnumSet.complementOf(EnumSet.of(Step.STATIC_ITEMS, Step.KEYWORD_PSS_TOP,
				Step.THIS_TRAVERSING_ACTION, Step.HOLDING_INSTANCE))));
	}

	private PSSScope() {
	}

	/**
	 * Returns the steps that apply in a context.
	 *
	 * @param c a context
	 * @return the steps of the walk in context c
	 */
	public static Set<Step> policy(Context c) {
		return POLICY.get(c);
	}

	/**
	 * Tells whether a context sees the action that contains the traversal: an in-line
	 * constraint and the right side of an action initializer (PSS 3.1 Sections 13.1.4
	 * and 11.3.1.1 d)).
	 *
	 * @param c a context
	 * @return true for those two contexts
	 */
	public static boolean seesTraversingAction(Context c) {
		return c == Context.INLINE_CONSTRAINT || c == Context.ACTION_INITIALIZER;
	}

	/**
	 * Resolves a path used at an instance.
	 *
	 * @param start the instance where the path is used
	 * @param path  a path of tokens separated by dots
	 * @param c     the context of the use
	 * @return the instance the path names, or null
	 */
	public static PSSInst resolve(PSSInst start, String path, Context c) {
		return resolve(start, path, c, null);
	}

	/**
	 * Resolves a path used at an instance.
	 *
	 * @param start the instance where the path is used
	 * @param path  a path of tokens separated by dots
	 * @param c     the context of the use
	 * @param lex   the lexical scope the path is written in, whose imports a static
	 *              constant or enum item is found through (PSS 3.1 Section 18.1.3); null
	 *              for that of start
	 * @return the instance the path names, or null
	 */
	public static PSSInst resolve(PSSInst start, String path, Context c, PSSLexicalScope lex) {
		Set<Step> steps = policy(c);
		String[] tokens = path.split("\\.", 2);

		PSSInst inst = null;
		// The initializer of a static constant reads no instance (PSS 3.1 Section 8.2);
		// the caller reports this, naming the constant.
		PSSRun run = start.runOrNull();
		boolean in_const = run != null && run.inConstEvaluation();
		if (steps.contains(Step.KEYWORD_THIS) && "this".equals(tokens[0])) {
			if (!in_const || nearestAction(start) != null)
				inst = thisAction(start, steps.contains(Step.THIS_TRAVERSING_ACTION));
		} else if (steps.contains(Step.KEYWORD_COMP) && "comp".equals(tokens[0])) {
			// PSS 3.1 Sections 9.1.4.1 g), 18.3 b): a struct or flow or resource object type
			// has no comp field, and its instance has no action whose comp it could read.
			PSSInst obj = objectScope(start);
			if (obj != null && in_const)
				return null;
			if (obj != null)
				PSSMessage.Error("PSS 3.1 Section 9.1.4.1 g)", "The reference \"comp\" should be used in an action; '"
						+ typeName(obj) + "' is a " + ((PSSStructModel) obj.getTypeModel()).getStructKind() + " type");
			PSSInst action = nearestAction(start);
			if (action == null && in_const)
				return null;
			if (action == null)
				PSSMessage.Error("", "The reference \"comp\" should be used in an action.");
			inst = action.findChild("comp");
		} else if (steps.contains(Step.KEYWORD_PSS_TOP) && "pss_top".equals(tokens[0])) {
			// pss_top is no keyword (PSS 3.1 Section 4.2): a field or local of that name
			// comes first.
			if (steps.contains(Step.ENCLOSING_SCOPES))
				inst = enclosingScopes(start, tokens[0], steps, 1);
			PSSInst top = start;
			// A package function invocation has no parent; its caller is its owner.
			while (inst == null && top != null && !top.getId().equals("pss_top"))
				top = top.getContainer();
			if (inst == null)
				inst = top;
		} else if (steps.contains(Step.ENCLOSING_SCOPES)) {
			inst = enclosingScopes(start, tokens[0], steps, 1);
		}

		if (steps.contains(Step.REST_OF_PATH) && inst != null && tokens.length > 1)
			inst = inst.findInstanceUnder(tokens[1]);

		if (steps.contains(Step.STATIC_ITEMS) && inst == null) {
			inst = findStatic(start, path, c, lex);
		}

		return inst;
	}

	/**
	 * The instance whose type models a name used at start is looked up in when it names
	 * no field: in an in-line constraint or on the right side of an action initializer,
	 * the action that traverses the one at start, as the name is written there and only
	 * the fields of the traversed action take precedence over it (PSS 3.1 Sections
	 * 13.1.4, 11.3.1.1 d)); elsewhere start.
	 *
	 * @param start the instance where the name is used
	 * @param c     the context of the use
	 * @return the traversing action, or start in another context or without one
	 */
	public static PSSInst staticScope(PSSInst start, Context c) {
		if (!seesTraversingAction(c))
			return start;
		PSSInst traversed = nearestAction(start);
		PSSInst traversing = traversed == null ? null : nearestAction(traversed.getParent());
		return traversing == null ? start : traversing;
	}

	/**
	 * Finds the static constant or enum item a name used at start names, from the scope
	 * of {@link #staticScope} outward. A static constant of the traversed action is one
	 * of its fields (PSS 3.1 Section 7.1.1), which {@link Step#ENCLOSING_SCOPES} finds
	 * first.
	 *
	 * @param start the instance where the name is used
	 * @param path  the name
	 * @param c     the context of the use
	 * @param lex   the lexical scope the name is written in; null for that of start
	 * @return the constant or item, or null
	 */
	public static PSSInst findStatic(PSSInst start, String path, Context c, PSSLexicalScope lex) {
		return staticScope(start, c).findStaticInst(path, lex);
	}

	/**
	 * The action, or the instance of a struct or flow or resource object type whose
	 * definition holds start, that {@code this} names. PSS 3.1 Section 13.1.4: in an in-line constraint,
	 * fields of the containing action that the traversed sub-action shadows are reached
	 * with {@code this}, so there it is the action that traverses the nearest one.
	 */
	private static PSSInst thisAction(PSSInst start, boolean traversing) {
		// In a struct or flow or resource object type, this is the instance of that type.
		PSSInst obj = objectScope(start);
		if (obj != null)
			return obj;
		PSSInst action_inner = nearestAction(start);
		PSSInst action_outer = action_inner == null || !traversing ? null : nearestAction(action_inner.getParent());
		if (action_outer != null)
			return action_outer;
		if (action_inner != null)
			return action_inner;
		PSSMessage.Error("", "The reference \"this\" should be used in an action.");
		return null;
	}

	/** The nearest action instance at or above inst, or null. */
	private static PSSInst nearestAction(PSSInst inst) {
		while (!(inst instanceof PSSActionInst) && inst != null)
			inst = inst.getParent();
		return inst;
	}

	/**
	 * The walk of {@link Step#ENCLOSING_SCOPES}: the first instance named id among the
	 * children of each instance from start up, going on from an action to the scope of
	 * the activity statement that traverses it, and from there up to the traversing
	 * action, at most max_traversals times, and only with {@link Step#TRAVERSING_ACTION}.
	 */
	private static PSSInst enclosingScopes(PSSInst start, String id, Set<Step> steps, int max_traversals) {
		PSSInst inst = null;
		PSSInst base = start;
		int traversals = 0;
		while (inst == null && base != null) {
			inst = base.findInstanceUnder(id);

			if (steps.contains(Step.STOP_AT_LOCAL_SCOPE) && base instanceof PSSIScope)
				break;

			// PSS 3.1 Section 18.3 b): a name in a struct or flow or resource object type
			// resolves in that type; the types and packages around it give their static
			// members only (Step.STATIC_ITEMS), not the fields of the instance holding it.
			if (base.getTypeModel() instanceof PSSStructModel && !steps.contains(Step.HOLDING_INSTANCE))
				break;

			// An expression in the definition of a component instance that is declared
			// inside another component instance is evaluated in the nested instance.
			if (base instanceof PSSComponentInst) {
				if (!steps.contains(Step.ENCLOSING_COMPONENT))
					break;
				PSSInst tmp = base;
				while (tmp != null) {
					tmp = tmp.getParent();
					if (tmp instanceof PSSComponentInst)
						base = tmp;
				}
			}

			// An action reaches component data through "comp.", "this." or "pss_top.".
			if (base instanceof PSSActionInst) {
				if (!steps.contains(Step.TRAVERSING_ACTION) || nearestAction(base.getParent()) == null
						|| traversals == max_traversals)
					break;
				traversals++;
				// The index of a repeat and the iterator of a foreach around the
				// traversal are in the scope of the traversal statement.
				base = ((PSSActionInst) base).traversalScope();
				continue;
			}

			base = base.getParent();
		}
		return inst;
	}

	/**
	 * Explains a name that is not visible where it is used, but that an action
	 * traversing the user's action declares: a field or handle of that action, or an
	 * index or iterator of its activity. A model that names it there has to pass the
	 * value down with an in-line constraint, which is the one place the LRM lets a
	 * traversal see the containing action (PSS 3.1 Sections 18.3 and 13.1.4).
	 *
	 * @param start the instance where the name is used
	 * @param id    the name, a single token
	 * @param c     the context of the use
	 * @return the explanation, or null when the name is visible at start or no
	 *         traversing action declares it
	 */
	public static String hiddenByTraversal(PSSInst start, String id, Context c) {
		Set<Step> steps = policy(c);
		// The left side of an initializer names a field of the traversed action only;
		// its caller reports a name it does not declare.
		if (!steps.contains(Step.ENCLOSING_SCOPES) || c == Context.ACTION_INIT_TARGET || resolve(start, id, c) != null)
			return null;
		Set<Step> any_level = EnumSet.copyOf(steps);
		any_level.add(Step.TRAVERSING_ACTION);
		PSSInst found = enclosingScopes(start, id, any_level, Integer.MAX_VALUE);
		PSSInst user = nearestAction(start);
		if (found == null || user == null)
			return null;
		boolean inline = c == Context.INLINE_CONSTRAINT;
		if (steps.contains(Step.TRAVERSING_ACTION) && nearestAction(user.getParent()) != null)
			user = nearestAction(user.getParent());
		PSSInst owner = nearestAction(found.getParent());

		String what;
		if (found.getParent() != owner)
			what = found.getParent() instanceof PSSRepeatInst ? "a repeat index in the activity of"
				: "a foreach iterator or index in the activity of";
		else if (found instanceof PSSActionInst)
			what = "an action handle of";
		else
			what = "a field of";
		String msg = "'" + id + "' is " + what + " the traversing action '" + typeName(owner) + "' and is not visible in ";
		msg += inline ? "an in-line constraint in '" + typeName(user) + "', which sees the fields of '" + typeName(user)
			+ "' and of the traversed action; " : "'" + typeName(user) + "'; ";
		if (found instanceof PSSActionInst && found.getParent() == owner)
			return msg + "traverse it in the activity of '" + typeName(owner) + "'";
		if (inline)
			return msg + "declare a rand field in '" + typeName(user) + "' and set it with an in-line constraint on the traversal of '"
				+ typeName(user) + "' (PSS 3.1 Section 13.1.4)";
		return msg + "pass the value to '" + typeName(user) + "' with an in-line constraint on its traversal"
			+ " (PSS 3.1 Section 13.1.4)";
	}

	/**
	 * The instance of a struct or flow or resource object type whose definition holds
	 * the code evaluated at start: the nearest instance at or above start whose type is
	 * such a type, reached through block scopes only.
	 *
	 * @param start the instance where a name is used
	 * @return the instance, or null when an action, a component or a function comes first
	 */
	public static PSSInst objectScope(PSSInst start) {
		for (PSSInst i = start; i != null; i = i.getParent()) {
			if (i.getTypeModel() instanceof PSSStructModel)
				return i;
			if (i instanceof PSSActionInst || i instanceof PSSComponentInst || i instanceof PSSFunctionInst)
				return null;
		}
		return null;
	}

	/**
	 * Explains a bare name used in a struct or flow or resource object type that the
	 * type does not declare, but that the action, struct or component holding its
	 * instance does. PSS 3.1 Section 18.3 b): a name in the definition of a type
	 * resolves in that type and in the static members of the types and packages around
	 * it; the instance that holds an object is none of them.
	 *
	 * @param start the instance where the name is used
	 * @param id    the name, a single token
	 * @param c     the context of the use
	 * @return the explanation, or null when start is in no such type or nothing that
	 *         holds it declares id
	 */
	public static String fieldOfHolder(PSSInst start, String id, Context c) {
		PSSInst obj = objectScope(start);
		if (obj == null || obj.getParent() == null || c == Context.ACTION_INIT_TARGET)
			return null;
		Set<Step> holding = EnumSet.copyOf(policy(c));
		holding.add(Step.HOLDING_INSTANCE);
		PSSInst found = enclosingScopes(obj.getParent(), id, holding, 0);
		if (found == null || found.getParent() == null)
			return null;
		return "'" + id + "' is a field of '" + typeName(found.getParent()) + "', which holds '" + obj.getId()
			+ "', and is not visible in the " + ((PSSStructModel) obj.getTypeModel()).getStructKind() + " type '"
			+ typeName(obj) + "'; a name in a type resolves in the type, and in the static members of the types"
			+ " and packages around it";
	}

	/**
	 * Finds the component field that a bare name in a package function may have
	 * meant. PSS 3.1 Section 18.3 c): a name in a function of a package resolves in
	 * the package, not in the component of the action that calls the function, so the
	 * function names such a field by its path from pss_top.
	 *
	 * @param start the instance where the name is used
	 * @param id    the name, a single token
	 * @return what names the field in the calling action's component or in the root
	 *         component: "the component field is 'pss_top.G'", or for a static constant
	 *         of the component, which is no instance member, "the static const is
	 *         'pss_top::K'"; null when start is not in a package function or neither
	 *         component has a data field of that name
	 */
	public static String componentFieldOfCaller(PSSInst start, String id) {
		PSSInst f = start;
		while (f != null && !(f instanceof PSSFunctionInst))
			f = f.getParent();
		if (f == null || f.getParent() != null)
			return null;
		PSSInst top = f;
		PSSInst caller_comp = null;
		for (PSSInst i = f.getContainer(); i != null; i = i.getContainer()) {
			if (caller_comp == null && i instanceof PSSActionInst) {
				PSSInst comp = i.findChild("comp");
				if (comp instanceof PSSComponentRefInst)
					caller_comp = ((PSSComponentRefInst) comp).getReference();
			}
			top = i;
		}
		for (PSSInst c : new PSSInst[] { caller_comp, top }) {
			if (!(c instanceof PSSComponentInst))
				continue;
			PSSInst field = c.findChild(id);
			if (field == null || field instanceof PSSActionInst || field instanceof PSSFunctionInst
					|| field instanceof PSSComponentInst)
				continue;
			String const_name = field.constOf();
			return const_name != null ? "the static const is '" + const_name + "'"
				: "the component field is '" + c.getHierarchyId() + "." + id + "'";
		}
		return null;
	}

	/**
	 * Finds the component whose non-static data field a bare name in a struct type
	 * may have meant. PSS 3.1 Section 9.1.4.1 g): a struct type declared in a component
	 * does not reference the non-static members of that component.
	 *
	 * @param start the instance where the name is used
	 * @param id    the name, a single token
	 * @return the name of the component that declares the struct type of start's scope
	 *         and a data field id, or null
	 */
	public static String componentOfStruct(PSSInst start, String id) {
		for (PSSInst i = start; i != null; i = i.getParent()) {
			if (i instanceof PSSActionInst || i instanceof PSSComponentInst || i instanceof PSSFunctionInst)
				return null;
			if (i.getTypeModel() instanceof PSSStructModel) {
				for (PSSModel m = i.getTypeModel().getParent(); m != null; m = m.getParent())
					if (m instanceof PSSComponentModel)
						return m.declaresField(id) ? m.getId() : null;
				return null;
			}
		}
		return null;
	}

	/**
	 * Finds the component whose data field a bare name in an action may have meant.
	 * PSS 3.1 Section 9.1.4.1 e): "Component data fields are accessed from actions
	 * relative to the comp field", so an action names a field of its component as
	 * comp.f.
	 *
	 * @param start the instance where the name is used
	 * @param id    the name, a single token
	 * @return the name of the component type of the comp of the action whose scope start
	 *         is in, when that component instance has a data field id that is no static
	 *         constant, which comp does not reach (9.1.4.1 f)); null otherwise, also when
	 *         start is in a function or a struct
	 */
	public static String componentOfAction(PSSInst start, String id) {
		PSSInst action = start;
		while (action != null && !(action instanceof PSSActionInst)) {
			if (action instanceof PSSFunctionInst || action instanceof PSSComponentInst
					|| action.getTypeModel() instanceof PSSStructModel)
				return null;
			action = action.getParent();
		}
		if (action == null)
			return null;
		PSSInst comp = action.findChild("comp");
		if (!(comp instanceof PSSComponentRefInst))
			return null;
		PSSInst c = ((PSSComponentRefInst) comp).getReference();
		if (c == null)
			return null;
		PSSInst field = c.findChild(id);
		if (field == null || field instanceof PSSActionInst || field instanceof PSSFunctionInst
				|| field instanceof PSSComponentInst || field.constOf() != null)
			return null;
		return c.getTypeModel().getId();
	}

	/**
	 * Tells whether a bare name that names nothing where it is used is a label in the
	 * activities of the action whose scope that is, or, in an in-line constraint, of the
	 * action that contains the traversal (PSS 3.1 Sections 11.3.1.1 c), 11.8.3 and
	 * 13.1.4), and what it labels. The label of a 'do' traversal names an action handle;
	 * the label of another statement names a sub-activity, through which a path reaches
	 * the action handles declared in it. The name is looked up as a label only after
	 * every field, local and iterator, which come first.
	 *
	 * @param start the instance where the name is used
	 * @param id    the name, a single token
	 * @param c     the context of the use
	 * @return true for the label of a 'do' traversal, false for the label of a named
	 *         sub-activity, null when id is no such label
	 */
	public static Boolean activityLabel(PSSInst start, String id, Context c) {
		if (c == Context.ACTION_INIT_TARGET)
			return null;
		PSSInst action = start;
		while (action != null && !(action instanceof PSSActionInst)) {
			// A function, a struct and a component do not see the names of an action.
			if (action instanceof PSSFunctionInst || action instanceof PSSComponentInst
					|| action.getTypeModel() instanceof PSSStructModel)
				return null;
			action = action.getParent();
		}
		if (action == null)
			return null;
		Boolean label = action.getTypeModel() instanceof PSSActionModel
				? ((PSSActionModel) action.getTypeModel()).activityLabel(id) : null;
		if (label != null || !seesTraversingAction(c))
			return label;
		PSSInst containing = nearestAction(action.getParent());
		return containing != null && containing.getTypeModel() instanceof PSSActionModel
				? ((PSSActionModel) containing.getTypeModel()).activityLabel(id) : null;
	}

	private static String typeName(PSSInst inst) {
		return inst.getTypeModel() != null ? inst.getTypeModel().getId() : inst.getId();
	}
}
