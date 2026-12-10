package pssgen.frontend;

import java.math.BigInteger;
import java.util.*;
import java.util.function.Function;
import org.antlr.v4.runtime.*;
import org.antlr.v4.runtime.tree.*;

import pssgen.activity.PSSActivity;
import pssgen.activity.PSSBindActivity;
import pssgen.activity.PSSForeachActivity;
import pssgen.activity.PSSIfElseActivity;
import pssgen.activity.PSSMatchActivity;
import pssgen.activity.PSSRepeatActivity;
import pssgen.activity.PSSRepeatWhileActivity;
import pssgen.activity.PSSScheduleActivity;
import pssgen.activity.PSSSelectActivity;
import pssgen.activity.PSSSelectBranchActivity;
import pssgen.activity.PSSSequenceActivity;
import pssgen.activity.PSSTraversalActivity;
import pssgen.expr.PSSAddExpression;
import pssgen.expr.PSSAggregateExpression;
import pssgen.expr.PSSBinaryExpression;
import pssgen.expr.PSSBitwiseAndExpression;
import pssgen.expr.PSSBitwiseNotExpression;
import pssgen.expr.PSSBitwiseOrExpression;
import pssgen.expr.PSSBitwiseXorExpression;
import pssgen.expr.PSSCastExpression;
import pssgen.expr.PSSComparisonContext;
import pssgen.expr.PSSConditionalExpression;
import pssgen.expr.PSSDivExpression;
import pssgen.expr.PSSDomainBoundExpression;
import pssgen.expr.PSSEqualExpression;
import pssgen.expr.PSSExpected;
import pssgen.expr.PSSExpression;
import pssgen.expr.PSSFunctionCallExpression;
import pssgen.expr.PSSGreaterEqualExpression;
import pssgen.expr.PSSGreaterThanExpression;
import pssgen.expr.PSSInExpression;
import pssgen.expr.PSSLeftShiftExpression;
import pssgen.expr.PSSLessEqualExpression;
import pssgen.expr.PSSLessThanExpression;
import pssgen.expr.PSSLiterals;
import pssgen.expr.PSSLogicalAndExpression;
import pssgen.expr.PSSLogicalNotExpression;
import pssgen.expr.PSSLogicalOrExpression;
import pssgen.expr.PSSMapExpression;
import pssgen.expr.PSSMemberPathElemExpression;
import pssgen.expr.PSSModExpression;
import pssgen.expr.PSSMulExpression;
import pssgen.expr.PSSNotEqualExpression;
import pssgen.expr.PSSOpenRangeListExpression;
import pssgen.expr.PSSOpenRangeValueExpression;
import pssgen.expr.PSSNullExpression;
import pssgen.expr.PSSPrimaryExpression;
import pssgen.expr.PSSRefPathExpression;
import pssgen.expr.PSSRightShiftExpression;
import pssgen.expr.PSSSubExpression;
import pssgen.expr.PSSTyped;
import pssgen.expr.PSSUnaryMinusExpression;
import pssgen.inst.PSSActionInitializer;
import pssgen.inst.PSSNamespaceInst;
import pssgen.inst.PSSScope;
import pssgen.model.PSSAccess;
import pssgen.model.PSSActionModel;
import pssgen.model.PSSAnnotationModel;
import pssgen.model.PSSArrayModel;
import pssgen.model.PSSAttrField;
import pssgen.model.PSSBoolModel;
import pssgen.model.PSSComponentDataDeclModel;
import pssgen.model.PSSComponentModel;
import pssgen.model.PSSDataDeclModel;
import pssgen.model.PSSDataInstModel;
import pssgen.model.PSSDataTypeModel;
import pssgen.model.PSSEntityRefModel;
import pssgen.model.PSSEnumModel;
import pssgen.model.PSSExecKind;
import pssgen.model.PSSFloatTypeModel;
import pssgen.model.PSSFlowRefModel;
import pssgen.model.PSSFunctionModel;
import pssgen.model.PSSFunctionParameter;
import pssgen.model.PSSFunctionParameterDir;
import pssgen.model.PSSFunctionPrototype;
import pssgen.model.PSSFunctionReturnType;
import pssgen.model.PSSImportStmtModel;
import pssgen.model.PSSIntModel;
import pssgen.model.PSSLexicalScope;
import pssgen.model.PSSListModel;
import pssgen.model.PSSMapModel;
import pssgen.model.PSSModel;
import pssgen.model.PSSObjectKind;
import pssgen.model.PSSPackageModel;
import pssgen.model.PSSPlatformQualifier;
import pssgen.model.PSSSetModel;
import pssgen.model.PSSStringModel;
import pssgen.model.PSSStructKind;
import pssgen.model.PSSStructModel;
import pssgen.model.PSSTypeCategory;
import pssgen.parser.PSSBaseVisitor;
import pssgen.parser.PSSParser;
import pssgen.proc.PSSAssignProcStmt;
import pssgen.proc.PSSBreakProcStmt;
import pssgen.proc.PSSContinueProcStmt;
import pssgen.proc.PSSDataDeclProcStmt;
import pssgen.proc.PSSDataInstProcStmt;
import pssgen.proc.PSSEmptyProcStmt;
import pssgen.proc.PSSExecBlock;
import pssgen.proc.PSSForeachProcStmt;
import pssgen.proc.PSSIfElseProcStmt;
import pssgen.proc.PSSMatchProcStmt;
import pssgen.proc.PSSProcStmt;
import pssgen.proc.PSSRepeatProcStmt;
import pssgen.proc.PSSRepeatWhileProcStmt;
import pssgen.proc.PSSReturnProcStmt;
import pssgen.proc.PSSSequenceProcStmt;
import pssgen.proc.PSSTargetCode;
import pssgen.proc.PSSVoidFunctionCallProcStmt;
import pssgen.proc.PSSWhileProcStmt;
import pssgen.solver.PSSConstraint;
import pssgen.solver.PSSDefaultDisableConstraint;
import pssgen.solver.PSSExpressionConstraint;
import pssgen.solver.PSSForeachConstraint;
import pssgen.solver.PSSIfConstraint;
import pssgen.solver.PSSUniqueConstraint;
import pssgen.util.PSSException;
import pssgen.util.PSSMessage;
import pssgen.util.PSSRun;
import pssgen.value.PSSBoolVal;
import pssgen.value.PSSIntVal;
import pssgen.value.PSSNumber;
import pssgen.value.PSSStringVal;
import pssgen.value.PSSRangeVal;
import pssgen.value.PSSVal;

/**
 * Builds the model of parse trees. Each visit method returns what it builds: an
 * expression, a type ({@link TypeSpec}), a statement, an activity, constraints
 * ({@link ConstraintSet}), a function prototype or parameter; declarations are
 * added to {@link #root}, the model they are declared in.
 */
public class PSSGenVisitor extends PSSBaseVisitor<Object> {

	/** A data type and the domain of an integer type's {@code in [...]}. */
	static final class TypeSpec {
		final PSSModel model;
		/** the closed ranges and single values of the domain; null when it has none */
		final PSSOpenRangeListExpression ranges;
		/**
		 * the open-ended items of the domain ({@code a..}, {@code ..b}), from the last
		 * to the first; they constrain the field after the ranges
		 */
		final List<PSSExpression> open_ended;
		/**
		 * the element type of an array, list or set type, or the value type of a map type,
		 * whose domain each element has; else null
		 */
		ParserRuleContext element;
		/** the key type of a map type, whose domain each key has; else null */
		ParserRuleContext key;

		TypeSpec(PSSModel model) {
			this(model, null, Collections.<PSSExpression>emptyList());
		}

		boolean hasDomain() {
			return ranges != null || !open_ended.isEmpty();
		}

		TypeSpec(PSSModel model, PSSOpenRangeListExpression ranges, List<PSSExpression> open_ended) {
			this.model = model;
			this.ranges = ranges;
			this.open_ended = open_ended;
		}
	}

	/** The constraints of a constraint set, and the default constraints written in it. */
	static final class ConstraintSet {
		final List<PSSConstraint> constraints = new ArrayList<PSSConstraint>();
		final List<PSSConstraint> defaults = new ArrayList<PSSConstraint>();

		void addAll(ConstraintSet other) {
			constraints.addAll(other.constraints);
			defaults.addAll(other.defaults);
		}
	}

	/** A package alias, 'import p as a;' (PSS 3.1 Section 18.1.4). */
	private static final class Alias {
		final String name;
		/** the source unit that declares it */
		final String file;
		/** its lexical scope, see m_import_scope */
		final ParseTree scope;
		final PSSParser.Import_stmtContext ctx;

		Alias(String name, ParseTree scope, PSSParser.Import_stmtContext ctx) {
			this.name = name;
			this.file = ctx.getStart().getTokenSource().getSourceName();
			this.scope = scope;
			this.ctx = ctx;
		}
	}

	/** the model that declarations are added to: the package, component, action, struct or enum being built */
	private PSSModel root;
	// The type models of every bool and every string declaration of this visitor's
	// model: declaring a field adds its type model to the declaring scope, so the
	// shared value types (PSSBoolModel.getInstance(), ...) are not used here.
	private final PSSBoolModel m_bool_type = new PSSBoolModel();
	private final PSSStringModel m_string_type = new PSSStringModel();
	/** where the names being built are written; set around each construct that decides it */
	private PSSScope.Context m_context;
	/** true while the statements of a pre_solve exec block are built */
	private boolean m_in_pre_solve;
	/** The field names declared so far in each type, for the uniqueness check. */
	private final Map<PSSModel, Set<String>> m_field_ids = new IdentityHashMap<PSSModel, Set<String>>();
	/**
	 * The activities of the action being built; their labels are checked when the
	 * action is complete, as a field may be declared after its activity.
	 */
	private List<PSSParser.Activity_declarationContext> m_activities = new ArrayList<PSSParser.Activity_declarationContext>();
	/**
	 * The body exec blocks of the action being built; checkCompoundBody checks them against
	 * its activities when the action is complete, as either may come first.
	 */
	private List<PSSParser.Target_code_exec_blockContext> m_bodies = new ArrayList<PSSParser.Target_code_exec_blockContext>();
	/**
	 * The package aliases declared so far, per namespace (PSS 3.1 Section 18.1.4): the
	 * alias names, each with the source file and the lexical scope that declares it.
	 */
	private final Map<PSSModel, List<Alias>> m_aliases = new IdentityHashMap<PSSModel, List<Alias>>();
	/**
	 * The lexical scope of the import statements being visited: the package declaration
	 * statement or component declaration around them, or the tree of a file at its top level.
	 */
	private ParseTree m_import_scope;
	/**
	 * The lexical scope whose imports apply to the names being visited (PSS 3.1 Section
	 * 18.1.3): the package declaration statement around them, or the global scope of
	 * their file. Null in a visitor of template text, whose names are in the scope of root.
	 */
	private PSSLexicalScope m_lexical;
	/**
	 * The checks of the annotation rules that resolve type names, in source order;
	 * checkAnnotations runs them once every declaration is known.
	 */
	private final List<Runnable> m_annotation_checks = new ArrayList<Runnable>();
	/**
	 * The checks of the labels at the top level of activities that have the name of a
	 * field, in source order; checkLabelNames runs them once every declaration is known.
	 */
	private final List<Runnable> m_label_checks = new ArrayList<Runnable>();
	/**
	 * The checks of the element types of template arrays, in source order;
	 * checkArrayElementTypes runs them once every declaration is known.
	 */
	private final List<Runnable> m_array_checks = new ArrayList<Runnable>();
	/**
	 * The checks of the left sides of the action initializer lists against the traversed
	 * action types, in source order; checkActionInitializers runs them once every
	 * declaration is known.
	 */
	private final List<Runnable> m_initializer_checks = new ArrayList<Runnable>();
	/**
	 * The checks of the types of the component data fields declared mutable, in source
	 * order; checkMutableFields runs them once every declaration is known.
	 */
	private final List<Runnable> m_mutable_checks = new ArrayList<Runnable>();
	/**
	 * The checks of the instance fields that may have a flow or resource object type, in
	 * source order; checkObjectFields runs them once every declaration is known.
	 */
	private final List<Runnable> m_object_field_checks = new ArrayList<Runnable>();
	/**
	 * The checks of the entity types that reference types name, in source order;
	 * checkReferenceTypes runs them once every declaration is known.
	 */
	private final List<Runnable> m_reference_checks = new ArrayList<Runnable>();
	/**
	 * The names of the fields of each type that are not static constants, those of its
	 * flow and resource object references, and the checks of the domain bounds and of the
	 * default constraints that may read one, in source order; checkDomainBounds runs them
	 * once every declaration is known.
	 */
	private final Map<PSSModel, Set<String>> m_plain_field_ids = new IdentityHashMap<PSSModel, Set<String>>();
	private final Map<PSSModel, Set<String>> m_object_ref_ids = new IdentityHashMap<PSSModel, Set<String>>();
	/**
	 * The block access modifier in effect in the body of each type (PSS 3.1 Section 17.4):
	 * it applies to the attributes declared after it in that body, and each body, a
	 * nested type's included, starts out public. A type without an entry, or with null, is
	 * public.
	 */
	private final Map<PSSModel, PSSAccess> m_block_access = new IdentityHashMap<PSSModel, PSSAccess>();
	private final List<Runnable> m_bound_checks = new ArrayList<Runnable>();
	/** The iterator and index names of the foreach constraints around the constraint being read. */
	private final Deque<String> m_foreach_ids = new ArrayDeque<String>();
	/**
	 * The declared type of each name of m_foreach_ids, in the same order: of an iterator,
	 * the element type of the collection, the value type of a map; of an index, the key
	 * type of a map (PSSExpected.iteratorType, indexType); as a function of the type that
	 * holds the constraint, giving null for none. As at the solve
	 * (PSSForeachConstraint.enter), a name of an enum type gives it to another operand,
	 * and a path from a name of another type is walked through it.
	 */
	private final Deque<Function<PSSModel, PSSModel>> m_foreach_types = new ArrayDeque<Function<PSSModel, PSSModel>>();
	/** The default and default disable constraints of the member constraints, by their source. */
	private final Map<PSSConstraint, PSSParser.Constraint_body_itemContext> m_default_items =
		new IdentityHashMap<PSSConstraint, PSSParser.Constraint_body_itemContext>();
	/** The names of the annotation types declared so far, without their package path. */
	private final Set<String> m_annotation_ids = new HashSet<String>();

	/**
	 * Constructs a visitor that adds declarations to root.
	 *
	 * @param root the model that top-level declarations are added to
	 */
	public PSSGenVisitor(PSSModel root) {
		this(root, PSSScope.Context.DECLARATION);
	}

	/**
	 * Constructs a visitor whose names, outside the constructs that decide their
	 * context, are written in a given context.
	 *
	 * @param root    the model that top-level declarations are added to
	 * @param context the context of names outside those constructs
	 */
	public PSSGenVisitor(PSSModel root, PSSScope.Context context) {
		this.root = root;
		m_context = context;
	}

	/** The top level of a source unit is the lexical scope of its import statements. */
	@Override
	public Object visitModel(PSSParser.ModelContext ctx) {
		ParseTree outer_scope = m_import_scope;
		PSSLexicalScope outer_lexical = m_lexical;
		checkImportsFirst(ctx.portable_stimulus_description());
		m_import_scope = ctx;
		m_lexical = new PSSLexicalScope(root, null);
		try {
			return visitChildren(ctx);
		} finally {
			m_import_scope = outer_scope;
			m_lexical = outer_lexical;
		}
	}

	/** The lexical scope of the names being visited (see m_lexical). */
	private PSSLexicalScope lexical() {
		return m_lexical != null ? m_lexical : root.lexical();
	}

	/**
	 * Adds a declaration to root, recording the lexical scope it is written in: the
	 * global package and a package are declared by several (see PSSModel.lexical).
	 */
	private <T extends PSSModel> T declare(T node) {
		node.setLexical(lexical());
		root.addChild(node);
		return node;
	}

	@Override
	public Object visitPackage_declaration(PSSParser.Package_declarationContext ctx) {
		// PSS 3.1 Section 18.1.1.1 a): several package statements of one name declare the
		// members of one package; 'package outer::inner' declares inner inside outer.
		PSSModel outer = root;
		PSSPackageModel node = null;
		for (PSSParser.Package_identifierContext elem : ctx.package_id_path().package_identifier()) {
			String id = elem.getText();
			node = null;
			for (PSSModel c : root.getChildren()) {
				if (c instanceof PSSPackageModel && c.getId().equals(id))
					node = (PSSPackageModel) c;
			}
			if (node == null) {
				// PSS 3.1 Section 18.1.4: a later source unit may add a package of the
				// name of an alias, the source unit of the alias may not.
				for (Alias a : m_aliases.getOrDefault(root, Collections.emptyList()))
					if (a.name.equals(id) && a.file.equals(ctx.getStart().getTokenSource().getSourceName()))
						rejectAliasOfPackage(a);
				node = new PSSPackageModel(id);
				root.addChild(node);
			}
			root = node;
		}

		checkImportsFirst(ctx.package_body_item());
		ParseTree outer_scope = m_import_scope;
		PSSLexicalScope outer_lexical = m_lexical;
		m_import_scope = ctx;
		m_lexical = new PSSLexicalScope(node, m_lexical);
		try {
			for (int i = 0; i < ctx.package_body_item().size(); i++) {
				visit(ctx.package_body_item(i));
			}
		} finally {
			m_import_scope = outer_scope;
			m_lexical = outer_lexical;
		}

		root = outer;

		return node;
	}


	@Override
	public Object visitImport_stmt(PSSParser.Import_stmtContext ctx) {
		String type_id = ctx.package_import_pattern().type_identifier().getText();

		PSSParser.Package_import_qualifierContext q = ctx.package_import_pattern().package_import_qualifier();
		// PSS 3.1 Section 18.1.4: 'import p as pp' names package p pp in this scope.
		String alias = q != null && q.package_import_alias() != null ? q.package_import_alias().package_identifier().getText() : "";
		if (!alias.isEmpty())
			declareAlias(new Alias(alias, m_import_scope, ctx));
		PSSImportStmtModel node = new PSSImportStmtModel(type_id, q != null && q.package_import_wildcard() != null, alias);
		declare(node);
		m_imports.put(node, ctx);

		return node;
	}

	/** The import statements of the model, with where they are written. */
	private final Map<PSSImportStmtModel, PSSParser.Import_stmtContext> m_imports =
		new LinkedHashMap<PSSImportStmtModel, PSSParser.Import_stmtContext>();

	/**
	 * Resolves the import statements, in the order they are written, and reports one that
	 * names no package, and an explicit import of a name that its package does not
	 * declare, that its namespace declares, or that another explicit import of the
	 * namespace imports from a different package. It runs once every source unit is
	 * visited, since an import may name a package that a later statement declares; an
	 * import takes effect from then on.
	 */
	public void checkImports() {
		List<PSSImportStmtModel> explicit = new ArrayList<PSSImportStmtModel>();
		for (Map.Entry<PSSImportStmtModel, PSSParser.Import_stmtContext> e : m_imports.entrySet()) {
			PSSImportStmtModel imp = e.getKey();
			PSSParser.Import_stmtContext ctx = e.getValue();
			if (imp.resolve() == null)
				PSSMessage.Error("IMPORT", PSSUnsupportedScan.located(ctx,
					"cannot find package '" + imp.getPackageId() + "'"));
			if (!imp.isExplicit())
				continue;
			if (!imp.findsMember())
				PSSMessage.Error("IMPORT", PSSUnsupportedScan.located(ctx,
					"package '" + imp.getPackageId() + "' declares no '" + imp.getMemberId() + "'"));
			// PSS 3.1 Section 18.1.3: an explicit import shall not import a name that the
			// importing namespace declares, nor import a name from two different packages.
			if (imp.scopeDeclaresMember())
				PSSMessage.Error("PSS 3.1 Section 18.1.3", PSSUnsupportedScan.located(ctx,
					"an explicit import shall not import a name that its namespace declares: '"
						+ PSSUnsupportedScan.sourceText(ctx) + "'"));
			for (PSSImportStmtModel other : explicit)
				if (other.getParent() == imp.getParent() && other.getMemberId().equals(imp.getMemberId())
					&& other.findPackage() != imp.findPackage())
					PSSMessage.Error("PSS 3.1 Section 18.1.3", PSSUnsupportedScan.located(ctx,
						"an explicit import shall not import a name that another one imports from a different package: '"
							+ PSSUnsupportedScan.sourceText(ctx) + "' follows '"
							+ PSSUnsupportedScan.sourceText(m_imports.get(other)) + "' at "
							+ PSSUnsupportedScan.located(m_imports.get(other), "").replaceAll(": $", "")));
			explicit.add(imp);
		}
	}

	/**
	 * PSS 3.1 Section 18.1.3: in its lexical scope, an import statement is preceded by
	 * import and compile if statements only. A ';' alone ends no statement, so it is none.
	 */
	private static void checkImportsFirst(List<? extends ParserRuleContext> items) {
		ParserRuleContext other = null;
		for (ParserRuleContext item : items) {
			ParseTree stmt = item;
			while (stmt instanceof PSSParser.Portable_stimulus_descriptionContext
				|| stmt instanceof PSSParser.Package_body_itemContext
				|| stmt instanceof PSSParser.Component_body_itemContext)
				stmt = stmt.getChild(stmt.getChildCount() - 1);
			if (stmt instanceof PSSParser.Import_stmtContext) {
				if (other != null)
					PSSMessage.Error("PSS 3.1 Section 18.1.3", PSSUnsupportedScan.located(
						(ParserRuleContext) stmt, "an import statement shall precede the other statements of its scope: '"
							+ PSSUnsupportedScan.sourceText((ParserRuleContext) stmt) + "' follows the statement at "
							+ PSSUnsupportedScan.located(other, "").replaceAll(": $", "")));
			} else if (other == null && !(stmt instanceof PSSParser.Stmt_terminatorContext)
				&& !(stmt instanceof PSSParser.Package_body_compile_ifContext)
				&& !(stmt instanceof PSSParser.Component_body_compile_ifContext))
				other = item;
		}
	}

	/**
	 * PSS 3.1 Section 18.1.4: a package alias does not have the name of a package that
	 * a previous or the current source unit adds to the same namespace, nor the name
	 * of another alias of its lexical scope.
	 */
	private void declareAlias(Alias alias) {
		for (PSSModel c : root.getChildren())
			if (c instanceof PSSPackageModel && c.getId().equals(alias.name))
				rejectAliasOfPackage(alias);
		List<Alias> aliases = m_aliases.computeIfAbsent(root, r -> new ArrayList<Alias>());
		for (Alias a : aliases)
			if (a.name.equals(alias.name) && a.scope == alias.scope)
				PSSMessage.Error("PSS 3.1 Section 18.1.4", PSSUnsupportedScan.located(alias.ctx,
					"two package aliases of one scope shall not have the same name '" + alias.name + "': '"
						+ alias.ctx.getText() + "'"));
		aliases.add(alias);
	}

	private static void rejectAliasOfPackage(Alias alias) {
		PSSMessage.Error("PSS 3.1 Section 18.1.4", PSSUnsupportedScan.located(alias.ctx,
			"a package alias shall not have the name of a package of its namespace, '" + alias.name + "': '"
				+ alias.ctx.getText() + "'"));
	}

	@Override
	public Object visitExtend_stmt(PSSParser.Extend_stmtContext ctx) {
		unsupported(ctx);
		return null;
	}

	@Override
	public Object visitComponent_declaration(PSSParser.Component_declarationContext ctx) {
		rejectTemplate(ctx, ctx.template_param_decl_list());
		if (ctx.component_super_spec() != null)
			visit(ctx.component_super_spec());
		String id = ctx.component_identifier().getText();

		PSSComponentModel node = new PSSComponentModel(id);

		declare(node);
		root = node;

		checkImportsFirst(ctx.component_body_item());
		ParseTree outer_scope = m_import_scope;
		m_import_scope = ctx;
		try {
			for (int i = 0; i < ctx.component_body_item().size(); i++) {
				visit(ctx.component_body_item(i));
			}
		} finally {
			m_import_scope = outer_scope;
		}

		root = node.getParent();

		return node;
	}

	@Override
	public Object visitOverride_declaration(PSSParser.Override_declarationContext ctx) {
		unsupported(ctx);
		return null;
	}

	@Override
	public Object visitComponent_pool_declaration(PSSParser.Component_pool_declarationContext ctx) {
		unsupported(ctx);
		return null;
	};

	@Override
	public Object visitComponent_data_declaration(PSSParser.Component_data_declarationContext ctx) {
		PSSUnsupportedScan.rejectLrm(ctx);

		PSSDataDeclModel decl = (PSSDataDeclModel) visit(ctx.data_declaration());
		// PSS 3.1 Section 18.3: a static const is a static member of the component type;
		// it also stays readable through an instance.
		PSSParser.Component_data_decl_qualifierContext qualifier = ctx.component_data_decl_qualifier();
		if (qualifier != null && qualifier.getChild(0).getText().equals("static"))
			decl.declStatic(root, lexical());
		boolean mutable = qualifier != null && qualifier.getText().equals("mutable");
		if (mutable)
			mutableComponentField(ctx, decl);
		if (qualifier == null || mutable)
			objectField(ctx, ctx.data_declaration().data_type());

		PSSComponentDataDeclModel data_decl = new PSSComponentDataDeclModel(decl, mutable);
		root.addComponentDataDecl(data_decl);
		declareAccess(decl.ids(), ctx.access_modifier());

		return data_decl;
	}

	/** Sets the block access modifier of the body being read (PSS 3.1 Section 17.4). */
	@Override
	public Object visitAttr_group(PSSParser.Attr_groupContext ctx) {
		m_block_access.put(root, PSSAccess.of(ctx.access_modifier().getText()));
		return null;
	}

	/**
	 * Records the access protection of the attributes ids that root declares: that of
	 * their own modifier, else the block modifier in effect (PSS 3.1 Section 17.4).
	 *
	 * @param ids      the attributes
	 * @param modifier their access modifier, or null when they have none
	 */
	private void declareAccess(List<String> ids, PSSParser.Access_modifierContext modifier) {
		PSSAccess access = modifier != null ? PSSAccess.of(modifier.getText()) : m_block_access.get(root);
		for (String id : ids)
			root.declareAccess(id, access);
	}

	/**
	 * Stops when ctx, a component data declaration with the qualifier mutable, declares
	 * component instances: PSS 3.1 Section 9.1.6 b) does not apply mutable to a component
	 * field, whose own fields are mutable only by their own qualifier. The type may be
	 * declared after the field (PSS 3.1 Section 18.2), so checkMutableFields resolves it.
	 */
	private void mutableComponentField(PSSParser.Component_data_declarationContext ctx, PSSDataDeclModel decl) {
		if (!(decl.getType() instanceof PSSDataTypeModel))
			return;
		PSSDataTypeModel type = (PSSDataTypeModel) decl.getType();
		m_mutable_checks.add(() -> {
			if (type.resolve() instanceof PSSComponentModel)
				PSSMessage.Error("PSS 3.1 Section 9.1.6", PSSUnsupportedScan.located(ctx,
					"The mutable qualifier is not applied to a component instance field: '" + ctx.getText() + "'"));
		});
	}

	/**
	 * Runs the checks of the bounds of the value domains, once every declaration of the
	 * model is known, and stops at the first that fails (PSS 3.1 Sections 7.2.1 and 8.2).
	 */
	public void checkDomainBounds() {
		for (Runnable check : m_bound_checks)
			check.run();
	}

	/**
	 * PSS 3.1 Section 7.2.1, Syntax 9: a bound of a value domain is a constant expression,
	 * whose operands Section 8.2 lists; a field that is not a static constant is none. A
	 * name in a bound of a field declaration resolves first in the type that holds the
	 * declaration (Section 18.3), so the first name of a path there, also after 'this',
	 * that this type declares as such a field reads that field: checkDomainBounds stops
	 * on it, as the field may be declared after the bound. A name that the type does not
	 * declare itself is not checked.
	 *
	 * @param ctx a data declaration among the members of the type being built
	 */
	private void checkDomainBounds(PSSParser.Data_declarationContext ctx) {
		List<PSSParser.Domain_open_range_valueContext> values = new ArrayList<PSSParser.Domain_open_range_valueContext>();
		collect(ctx.data_type(), PSSParser.Domain_open_range_valueContext.class, values);
		if (values.isEmpty())
			return;
		PSSModel type = root;
		ParserRuleContext parent = ctx.getParent();
		ParserRuleContext owner = parent instanceof PSSParser.Attr_fieldContext
			|| parent instanceof PSSParser.Component_data_declarationContext ? parent : ctx;
		for (PSSParser.Domain_open_range_valueContext value : values) {
			List<PSSParser.Ref_pathContext> paths = new ArrayList<PSSParser.Ref_pathContext>();
			collect(value, PSSParser.Ref_pathContext.class, paths);
			for (PSSParser.Ref_pathContext path : paths) {
				PSSParser.Member_path_elemContext head = firstName(path);
				if (head == null)
					continue;
				String name = head.path_identifier().getText();
				m_bound_checks.add(() -> {
					Set<String> fields = m_plain_field_ids.get(type);
					if (fields != null && fields.contains(name))
						PSSMessage.Error("PSS 3.1 Section 7.2.1", PSSUnsupportedScan.located(head,
							"The domain bound '" + PSSUnsupportedScan.sourceText(value) + "' reads the field '" + name
								+ "' of '" + type.getId() + "'; a domain bound is a constant expression: '"
								+ PSSUnsupportedScan.sourceText(owner) + "'"));
				});
			}
		}
	}

	/**
	 * PSS 3.1 Section 13.1.11: the value of a default constraint is a constant expression,
	 * and by f) a default or default disable constraint is not conditioned on a
	 * non-constant expression. As for a domain bound, the first name of a path in expr
	 * that the type holding the constraint declares as a field that is not a static
	 * constant, or as a flow or resource object reference, reads that field, so expr is
	 * no constant expression: checkDomainBounds stops on it. Only member constraints are checked; a name in an in-line constraint
	 * resolves in the traversed action first. A bare name whose expected type is an enum
	 * type with an item of that name names the item (Sections 8.4.3 and 18.3 a)), as
	 * PSSExpected.attach gives it when the constraint is built: see expectedNames.
	 *
	 * @param expr the value of item, or the condition of an if constraint around item
	 * @param item a default or default disable constraint of a member constraint
	 */
	private void checkDefaultConstant(ParserRuleContext expr, PSSParser.Constraint_body_itemContext item) {
		PSSModel type = root;
		boolean value = expr.getParent() == item;
		Map<PSSParser.Ref_pathContext, Function<PSSModel, PSSModel>> expected =
			new IdentityHashMap<PSSParser.Ref_pathContext, Function<PSSModel, PSSModel>>();
		List<PSSParser.Member_path_elemContext> attribute = value ? item.hierarchical_id().member_path_elem() : null;
		Written w = written();
		expectedNames(expr, attribute == null ? null : h -> pathType(h, attribute, w), w, expected);
		List<PSSParser.Ref_pathContext> paths = new ArrayList<PSSParser.Ref_pathContext>();
		collect(expr, PSSParser.Ref_pathContext.class, paths);
		for (PSSParser.Ref_pathContext path : paths) {
			PSSParser.Member_path_elemContext head = firstName(path);
			if (head == null)
				continue;
			String name = head.path_identifier().getText();
			// A foreach iterator or index hides a field of the same name, which this.name still names.
			if (m_foreach_ids.contains(name) && !path.getText().startsWith("this."))
				continue;
			Function<PSSModel, PSSModel> enumType = path.getText().equals(name) ? expected.get(path) : null;
			m_bound_checks.add(() -> {
				Set<String> fields = m_plain_field_ids.get(type);
				Set<String> refs = m_object_ref_ids.get(type);
				if ((fields == null || !fields.contains(name)) && (refs == null || !refs.contains(name)))
					return;
				if (enumType != null) {
					PSSEnumModel e = PSSExpected.enumOf(enumType.apply(type));
					if (e != null && e.hasEnumItem(name))
						return;
				}
				String read = "'" + PSSUnsupportedScan.sourceText(expr) + "', which reads the field '" + name
					+ "' of '" + type.getId() + "'";
				PSSMessage.Error("PSS 3.1 Section 13.1.11", PSSUnsupportedScan.located(item, value
					? "The value of the default constraint is " + read + "; a default value is a constant expression: '"
					: "The default constraint is conditioned on " + read
						+ "; a default constraint may not be conditioned on a non-constant expression: '")
					+ PSSUnsupportedScan.sourceText(item) + "'");
			});
		}
	}

	/**
	 * Records in out the expected type of each path in tree that PSSExpected.attach gives
	 * one when the expression is built (PSS 3.1 Section 8.4.3): tree has the expected type
	 * e, which a parenthesized expression and the second and third operands of '?:' keep,
	 * and which a value list or map literal passes on as the element, key and value types;
	 * the right operand of '==' and '!=', and each item of 'in', take the declared type of
	 * the left operand (declaredType). Every other operand, also a subscript and an
	 * argument of a call, gets none. A type is a function of the type that holds the
	 * constraint, applied once every declaration of the model is known.
	 */
	private static void expectedNames(ParseTree tree, Function<PSSModel, PSSModel> e, Written w,
			Map<PSSParser.Ref_pathContext, Function<PSSModel, PSSModel>> out) {
		if (tree instanceof PSSParser.ExpressionContext) {
			PSSParser.ExpressionContext x = (PSSParser.ExpressionContext) tree;
			List<PSSParser.ExpressionContext> ops = x.expression();
			if (x.primary() != null && x.unary_operator() == null) {
				expectedNames(x.primary(), e, w, out);
				return;
			}
			if (ops.size() == 3) {
				expectedNames(ops.get(0), null, w, out);
				expectedNames(ops.get(1), e, w, out);
				expectedNames(ops.get(2), e, w, out);
				return;
			}
			if (x.binary_operator_precedence8() != null) {
				expectedNames(ops.get(0), null, w, out);
				expectedNames(ops.get(1), declaredType(ops.get(0), w), w, out);
				return;
			}
			if (x.getChildCount() > 1 && x.getChild(1).getText().equals("in")) {
				Function<PSSModel, PSSModel> left = declaredType(ops.get(0), w);
				expectedNames(ops.get(0), null, w, out);
				if (x.open_range_list() != null) {
					for (PSSParser.Open_range_valueContext v : x.open_range_list().open_range_value())
						for (PSSParser.ExpressionContext bound : v.expression())
							expectedNames(bound, left, w, out);
					return;
				}
				PSSParser.Value_list_literalContext list = valueList(ops.get(1));
				if (list == null) {
					expectedNames(ops.get(1), null, w, out);
				} else {
					for (PSSParser.ExpressionContext item : list.expression())
						expectedNames(item, left, w, out);
				}
				return;
			}
		} else if (tree instanceof PSSParser.Constant_expressionContext || tree instanceof PSSParser.PrimaryContext
				|| tree instanceof PSSParser.Aggregate_literalContext) {
			for (int i = 0; i < tree.getChildCount(); i++)
				expectedNames(tree.getChild(i), e, w, out);
			return;
		} else if (tree instanceof PSSParser.Paren_exprContext) {
			expectedNames(((PSSParser.Paren_exprContext) tree).expression(), e, w, out);
			return;
		} else if (tree instanceof PSSParser.Value_list_literalContext) {
			Function<PSSModel, PSSModel> element = e == null ? null : h -> PSSExpected.elementType(e.apply(h));
			for (PSSParser.ExpressionContext item : ((PSSParser.Value_list_literalContext) tree).expression())
				expectedNames(item, element, w, out);
			return;
		} else if (tree instanceof PSSParser.Map_literalContext) {
			Function<PSSModel, PSSModel> key = e == null ? null : h -> {
				PSSMapModel m = PSSExpected.mapOf(e.apply(h));
				return m == null ? null : m.getKeyType();
			};
			Function<PSSModel, PSSModel> val = e == null ? null : h -> {
				PSSMapModel m = PSSExpected.mapOf(e.apply(h));
				return m == null ? null : m.getValueType();
			};
			for (PSSParser.Map_literal_itemContext item : ((PSSParser.Map_literalContext) tree).map_literal_item()) {
				expectedNames(item.expression(0), key, w, out);
				expectedNames(item.expression(1), val, w, out);
			}
			return;
		} else if (tree instanceof PSSParser.Ref_pathContext && e != null) {
			out.put((PSSParser.Ref_pathContext) tree, e);
		}
		for (int i = 0; i < tree.getChildCount(); i++)
			expectedNames(tree.getChild(i), null, w, out);
	}

	/** The value list literal that x is, also in parentheses; else null. */
	private static PSSParser.Value_list_literalContext valueList(PSSParser.ExpressionContext x) {
		while (x.primary() != null && x.unary_operator() == null && x.primary().paren_expr() != null)
			x = x.primary().paren_expr().expression();
		if (x.primary() == null || x.unary_operator() != null || x.primary().aggregate_literal() == null)
			return null;
		return x.primary().aggregate_literal().value_list_literal();
	}

	/**
	 * The declared type that the operand x gives another operand as its expected type
	 * (PSSExpected.typeOf), where the declarations alone give it: a path of fields and
	 * subscripts whose first name may also be a static constant or enum item, qualified or
	 * not by a type or package without parameters, or a foreach iterator or index, with no
	 * super, part-select or call other than a collection method (see pathType), also in
	 * parentheses; and a '?:' of such paths, whose type is that of its second
	 * operand, else its third. Null for any other operand.
	 */
	private static Function<PSSModel, PSSModel> declaredType(PSSParser.ExpressionContext x, Written w) {
		return declaredType(x, w, 0);
	}

	/**
	 * As declaredType(x, w), with the last drop subscripts of a path left out: the
	 * collection of a foreach constraint whose index its expression holds.
	 */
	private static Function<PSSModel, PSSModel> declaredType(PSSParser.ExpressionContext x, Written w, int drop) {
		if (x.unary_operator() != null)
			return null;
		if (x.expression().size() == 3) {
			Function<PSSModel, PSSModel> then = declaredType(x.expression(1), w, drop);
			Function<PSSModel, PSSModel> other = declaredType(x.expression(2), w, drop);
			return h -> {
				PSSModel t = then == null ? null : then.apply(h);
				return t != null || other == null ? t : other.apply(h);
			};
		}
		if (x.primary() == null)
			return null;
		if (x.primary().paren_expr() != null)
			return declaredType(x.primary().paren_expr().expression(), w, drop);
		PSSParser.Ref_pathContext path = x.primary().ref_path();
		if (path == null || path.bit_slice() != null)
			return null;
		PSSParser.Static_ref_pathContext s = path.static_ref_path();
		String qualifier = null;
		if (s != null && s.getChildCount() > 1) {
			for (PSSParser.Type_identifier_elemContext q : s.type_identifier_elem())
				if (!q.template_param_value_list().isEmpty())
					return null;
			String text = s.getText();
			qualifier = text.substring(0, text.length() - s.member_path_elem().getText().length() - 2);
		} else if (firstName(path) == null) {
			return null;
		}
		List<PSSParser.Member_path_elemContext> elems = new ArrayList<PSSParser.Member_path_elemContext>();
		if (s != null)
			elems.add(s.member_path_elem());
		if (path.hierarchical_id() != null)
			elems.addAll(path.hierarchical_id().member_path_elem());
		String q = qualifier;
		return h -> pathType(h, q, elems, w, drop);
	}

	/**
	 * The declared type of the field or element that elems lead to: the first name, after
	 * a leading this, is a field of holder or of the type that encloses it, nearest first;
	 * else, without this, a static constant or enum item found from holder outward with
	 * the imports in effect in w (PSSExpected.staticType). With a qualifier, as in
	 * p::K.x, the first name is a static constant or enum item that the type or package
	 * the qualifier names from holder declares. A first name that is a foreach iterator or
	 * index around the constraint has the type w gives it. Each subscript takes the element
	 * type, or the value type of a map, and to_list(), to_set(), keys() and values() of a
	 * collection the collection type they return (PSSExpected.methodType). Null where an
	 * element is any other call or a slice, or a name is not found.
	 */
	private static PSSModel pathType(PSSModel holder, List<PSSParser.Member_path_elemContext> elems,
			Written w) {
		return pathType(holder, null, elems, w, 0);
	}

	/**
	 * As pathType(holder, elems, w), for a path that qualifier, unless null, qualifies,
	 * with the last drop subscripts of its last element left out.
	 */
	private static PSSModel pathType(PSSModel holder, String qualifier, List<PSSParser.Member_path_elemContext> elems,
			Written w, int drop) {
		int first = qualifier == null && elems.size() > 1 && elems.get(0).path_identifier().getText().equals("this")
			? 1 : 0;
		PSSModel t = null;
		try {
			for (int i = first; i < elems.size(); i++) {
				PSSParser.Member_path_elemContext e = elems.get(i);
				if (e.slice_bounds() != null)
					return null;
				String n = e.path_identifier().getText();
				if (e.function_parameter_list() != null) {
					if (i == first || !e.function_parameter_list().expression().isEmpty())
						return null;
					t = PSSExpected.methodType(t, n);
				} else if (i == first && qualifier != null) {
					PSSModel d = holder.findQualifier(qualifier.isEmpty() ? "::" : qualifier, w.lex);
					t = d == null ? null : PSSExpected.memberStaticType(d, n);
				} else if (i == 0 && w.vars.containsKey(n)) {
					t = w.vars.get(n).apply(holder);
				} else if (i == first) {
					for (PSSModel s = holder; s != null && t == null; s = first == 1 ? null : s.getParent())
						t = s.fieldType(n);
					if (t == null && first == 0)
						t = PSSExpected.staticType(holder, n, w.lex);
				} else {
					if (t instanceof PSSDataTypeModel)
						t = ((PSSDataTypeModel) t).resolve();
					t = t == null ? null : t.fieldType(n);
				}
				int subscripts = e.expression().size() - (i == elems.size() - 1 ? drop : 0);
				for (int k = 0; k < subscripts && t != null; k++) {
					PSSMapModel m = PSSExpected.mapOf(t);
					t = m != null ? m.getValueType() : PSSExpected.elementType(t);
				}
				if (t == null)
					return null;
			}
		} catch (PSSException x) {
			return null;
		}
		return t;
	}

	/**
	 * Where the names of a constraint are written, for the static checks of
	 * checkDefaultConstant: the lexical scope, whose imports apply to them, and the
	 * expected types of the foreach iterators and indexes around the constraint, which
	 * hide any other declaration of their names.
	 */
	private static final class Written {
		final PSSLexicalScope lex;
		final Map<String, Function<PSSModel, PSSModel>> vars;

		Written(PSSLexicalScope lex, Map<String, Function<PSSModel, PSSModel>> vars) {
			this.lex = lex;
			this.vars = vars;
		}
	}

	/** Where the constraint being read is written (see Written). */
	private Written written() {
		Map<String, Function<PSSModel, PSSModel>> vars = new HashMap<String, Function<PSSModel, PSSModel>>();
		Iterator<String> ids = m_foreach_ids.iterator();
		Iterator<Function<PSSModel, PSSModel>> types = m_foreach_types.iterator();
		while (ids.hasNext())
			vars.putIfAbsent(ids.next(), types.next());
		return new Written(lexical(), vars);
	}

	/** Adds to found the nodes of class k in tree, in source order, those inside another such node included. */
	private static <T extends ParseTree> void collect(ParseTree tree, Class<T> k, List<T> found) {
		if (k.isInstance(tree))
			found.add(k.cast(tree));
		for (int i = 0; i < tree.getChildCount(); i++)
			collect(tree.getChild(i), k, found);
	}

	/**
	 * The element of path that a name resolution starts at: its first element, or the
	 * one after 'this'; null for a path that starts with a type or package qualifier or
	 * with 'super', and for one whose first element is a function call.
	 */
	private static PSSParser.Member_path_elemContext firstName(PSSParser.Ref_pathContext path) {
		List<PSSParser.Member_path_elemContext> elems = new ArrayList<PSSParser.Member_path_elemContext>();
		PSSParser.Static_ref_pathContext s = path.static_ref_path();
		if (s != null) {
			if (s.getChildCount() != 1)
				return null;
			elems.add(s.member_path_elem());
		} else if (!(path.getChild(0) instanceof PSSParser.Hierarchical_idContext)) {
			return null;
		}
		if (path.hierarchical_id() != null)
			elems.addAll(path.hierarchical_id().member_path_elem());
		int first = elems.size() > 1 && elems.get(0).path_identifier().getText().equals("this") ? 1 : 0;
		PSSParser.Member_path_elemContext head = elems.get(first);
		return head.function_parameter_list() == null ? head : null;
	}

	/** True when ctx, a data declaration, declares fields of a type that are not static constants. */
	private static boolean declaresPlainFields(PSSParser.Data_declarationContext ctx) {
		ParserRuleContext parent = ctx.getParent();
		if (parent instanceof PSSParser.Attr_fieldContext) {
			PSSParser.Rand_or_static_constContext q = ((PSSParser.Attr_fieldContext) parent).rand_or_static_const();
			return q == null || q.getText().equals("rand");
		}
		if (parent instanceof PSSParser.Component_data_declarationContext) {
			PSSParser.Component_data_decl_qualifierContext q =
				((PSSParser.Component_data_declarationContext) parent).component_data_decl_qualifier();
			return q == null || !q.getChild(0).getText().equals("static");
		}
		return false;
	}

	/**
	 * Runs the checks of the component data declarations with the qualifier mutable,
	 * once every declaration of the model is known, and stops at the first that fails.
	 */
	public void checkMutableFields() {
		for (Runnable check : m_mutable_checks)
			check.run();
	}

	/**
	 * Stops when ctx, an instance field of root, has a buffer, stream, state or resource
	 * object type t, or a collection of one, and root is no object of the kind of t. PSS
	 * 3.1 Sections 9.3.1 c), 9.3.2, 9.3.3 and 9.4.1 declare an instance field of such a type
	 * only in an object type of the same kind, as its data attribute; an action refers to an
	 * object with an input or output (lock or share) reference instead. The type may be
	 * declared after the field (PSS 3.1 Section 18.2), so checkObjectFields resolves it.
	 */
	private void objectField(ParserRuleContext ctx, PSSParser.Data_typeContext t) {
		List<PSSDataTypeModel> types = new ArrayList<PSSDataTypeModel>();
		namedTypes(t, types);
		if (types.isEmpty())
			return;
		PSSModel scope = root;
		m_object_field_checks.add(() -> {
			for (PSSDataTypeModel type : types) {
				// A type that does not resolve is reported where the field is used, which
				// may be never, as for a field of an action that is not traversed.
				PSSModel decl;
				try {
					decl = type.resolve();
				} catch (PSSException e) {
					continue;
				}
				if (!(decl instanceof PSSStructModel))
					continue;
				PSSStructKind kind = ((PSSStructModel) decl).getStructKind();
				if (!kind.isObject())
					continue;
				if (scope instanceof PSSStructModel && ((PSSStructModel) scope).getStructKind().equals(kind))
					continue;
				String k = kind.toString();
				String section = k.equals("buffer") ? "9.3.1" : k.equals("stream") ? "9.3.2"
					: k.equals("state") ? "9.3.3" : "9.4.1";
				String refs = k.equals("resource") ? "a lock or share" : "an input or output";
				String hint = scope instanceof PSSActionModel ? "; an action declares " + refs + " reference instead" : "";
				PSSMessage.Error("PSS 3.1 Section " + section, PSSUnsupportedScan.located(ctx, "An instance field of "
					+ k + " type '" + type.getText() + "' is declared only in a " + k + " type, as its data attribute"
					+ hint + ": '" + PSSUnsupportedScan.sourceText(ctx) + "'"));
			}
		});
	}

	/**
	 * Adds to out the types named by t and, for a collection, by its element, key and value
	 * types, each resolved in root. The grammar takes a bare type name as an enum type
	 * first, so a name of any user-defined type may come as one.
	 */
	private void namedTypes(PSSParser.Data_typeContext t, List<PSSDataTypeModel> out) {
		if (t.type_identifier() != null) {
			out.add(new PSSDataTypeModel(root, t.type_identifier().getText(), lexical()));
			return;
		}
		PSSParser.Scalar_data_typeContext s = t.scalar_data_type();
		if (s != null) {
			if (s.enum_type() != null && s.enum_type().domain_open_range_list() == null)
				out.add(new PSSDataTypeModel(root, s.enum_type().enum_type_identifier().getText(), lexical()));
			return;
		}
		PSSParser.Collection_typeContext c = t.collection_type();
		if (c == null)
			return;
		if (c.array_type() != null)
			namedTypes(c.array_type().data_type(), out);
		else if (c.list_type() != null)
			namedTypes(c.list_type().data_type(), out);
		else if (c.set_type() != null)
			namedTypes(c.set_type().data_type(), out);
		else
			for (PSSParser.Data_typeContext d : c.map_type().data_type())
				namedTypes(d, out);
	}

	/**
	 * Runs the checks of the instance fields of flow and resource object types, once every
	 * declaration of the model is known, and stops at the first that fails.
	 */
	public void checkObjectFields() {
		for (Runnable check : m_object_field_checks)
			check.run();
	}

	/**
	 * Checks where the reference type ctx, of the entity type entity, is used (PSS 3.1
	 * Section 7.10.1 a)): no static constant and no field of a struct, flow or resource
	 * object type has one, and a field has a component reference type. The entity type
	 * may be declared after the reference (PSS 3.1 Section 18.2), so checkReferenceTypes
	 * resolves it; a reference to an action or to a flow or resource object, which a
	 * variable, parameter or return value may have, is not supported.
	 */
	private void referenceType(PSSParser.Data_typeContext ctx, PSSDataTypeModel entity) {
		ParserRuleContext decl = ctx.getParent() instanceof PSSParser.Data_declarationContext
				? ctx.getParent().getParent() : null;
		boolean field = decl instanceof PSSParser.Attr_fieldContext
				|| decl instanceof PSSParser.Component_data_declarationContext
				|| decl instanceof PSSParser.Const_field_declarationContext
				|| decl instanceof PSSParser.Activity_data_fieldContext;
		if (decl instanceof PSSParser.Const_field_declarationContext
				|| decl instanceof PSSParser.Attr_fieldContext && ((PSSParser.Attr_fieldContext) decl).rand_or_static_const() != null
				|| decl instanceof PSSParser.Component_data_declarationContext
						&& ((PSSParser.Component_data_declarationContext) decl).component_data_decl_qualifier() != null
						&& ((PSSParser.Component_data_declarationContext) decl).component_data_decl_qualifier().getText().startsWith("static"))
			PSSMessage.Error("PSS 3.1 Section 7.10.1", PSSUnsupportedScan.located(decl,
					"A static constant shall not have a reference type: '" + PSSUnsupportedScan.sourceText(decl) + "'"));
		if (field && root instanceof PSSStructModel)
			PSSMessage.Error("PSS 3.1 Section 7.10.1", PSSUnsupportedScan.located(decl, "A field of a "
					+ ((PSSStructModel) root).getStructKind() + " type shall not have a reference type; '"
					+ root.getId() + "' declares one: '" + PSSUnsupportedScan.sourceText(decl) + "'"));
		ParserRuleContext where = field ? decl : ctx;
		m_reference_checks.add(() -> {
			PSSModel type = entity.resolve();
			if (type == null)
				PSSMessage.Error("PSS 3.1 Section 18.3", PSSUnsupportedScan.located(ctx.reference_type(),
						entity.notDeclared()));
			if (type instanceof PSSComponentModel)
				return;
			boolean object = type instanceof PSSStructModel && ((PSSStructModel) type).getStructKind().isObject();
			if (!(type instanceof PSSActionModel) && !object)
				PSSMessage.Error("PSS 3.1 Section 7.10", PSSUnsupportedScan.located(ctx.reference_type(), "'"
						+ entity.getText() + "' is no action, component, flow or resource object type, and a"
						+ " reference type refers to one of those: '" + PSSUnsupportedScan.sourceText(where) + "'"));
			if (field)
				PSSMessage.Error("PSS 3.1 Section 7.10.1", PSSUnsupportedScan.located(where, "A field has a component"
						+ " reference type only, and '" + entity.getText() + "' is no component type: '"
						+ PSSUnsupportedScan.sourceText(where) + "'"));
			PSSMessage.Error("UNSUPPORTED", PSSUnsupportedScan.located(ctx, PSSMessage.unsupported(
					PSSUnsupportedScan.ENTITY_REFERENCE, PSSUnsupportedScan.sourceText(ctx))));
		});
	}

	/** The type identifier that t, an entity type identifier, is made of. */
	private static PSSParser.Type_identifierContext typeIdentifier(ParserRuleContext t) {
		while (!(t instanceof PSSParser.Type_identifierContext))
			t = (ParserRuleContext) t.getChild(0);
		return (PSSParser.Type_identifierContext) t;
	}

	/**
	 * Runs the checks of the entity types of the reference types, once every declaration
	 * of the model is known, and stops at the first that fails.
	 */
	public void checkReferenceTypes() {
		for (Runnable check : m_reference_checks)
			check.run();
	}

	@Override
	public Object visitEnum_declaration(PSSParser.Enum_declarationContext ctx) {
		PSSUnsupportedScan.rejectLrm(ctx);
		String enum_id = ctx.enum_identifier().getText();
		PSSEnumModel node = new PSSEnumModel(enum_id);
		declare(node);
		root = node;

		for (int i = 0; i < ctx.enum_item().size(); i++) {
			visit(ctx.enum_item(i));
		}

		root = node.getParent();
		return node;
	}

	@Override
	public Object visitEnum_item(PSSParser.Enum_itemContext ctx) {
		String id = ctx.identifier().getText();

		PSSEnumModel enum_model = (PSSEnumModel) root;

		if (ctx.constant_expression() != null) {
			PSSExpression expression = (PSSExpression) visit(ctx.constant_expression());
			List<PSSParser.IdentifierContext> names = new ArrayList<PSSParser.IdentifierContext>();
			collect(ctx.constant_expression(), PSSParser.IdentifierContext.class, names);
			if (names.isEmpty()) {
				enum_model.addEnumItem(id, pssgen.expr.PSSTyped.enumItem(expression));
			} else {
				// A name resolves once every declaration is known (PSS 3.1 Section 18.3).
				PSSModel scope = enum_model.getParent();
				PSSLexicalScope lex = lexical();
				enum_model.addEnumItem(id, () -> enumItemValue(ctx, expression, scope, lex));
				m_enums.add(enum_model);
			}
		} else {
			enum_model.addEnumItem(id);
		}
		enum_model.setItemWhere(id, PSSUnsupportedScan.located(ctx, ""));

		return null;
	}

	@Override
	public Object visitFunction_return_type(PSSParser.Function_return_typeContext ctx) {
		if (ctx.data_type() == null)
			return PSSFunctionReturnType.VOID;
		TypeSpec type = (TypeSpec) visit(ctx.data_type());
		return PSSFunctionReturnType.valueOf(type.model);
	}

	@Override
	public Object visitObject_kind(PSSParser.Object_kindContext ctx) {
		return PSSObjectKind.valueOf(ctx.getText());
	}

	@Override
	public Object visitStruct_kind(PSSParser.Struct_kindContext ctx) {
		return PSSStructKind.valueOf(ctx.getText());
	}

	@Override
	public Object visitType_category(PSSParser.Type_categoryContext ctx) {
		PSSUnsupportedScan.rejectLrm(ctx);
		return PSSTypeCategory.valueOf(ctx.getText());
	}

	@Override
	public Object visitRef_type_category(PSSParser.Ref_type_categoryContext ctx) {
		PSSUnsupportedScan.rejectLrm(ctx);
		return PSSTypeCategory.valueOf(ctx.getText());
	}

	/** Returns the struct category; numeric is reported. */
	@Override
	public Object visitPlain_type_category(PSSParser.Plain_type_categoryContext ctx) {
		PSSUnsupportedScan.rejectLrm(ctx);
		return PSSTypeCategory.STRUCT;
	}

	/** The category of a 'ref' parameter: ref_type_category, or struct for 'ref' 'struct'. */
	private PSSTypeCategory refCategory(PSSParser.Ref_type_categoryContext category) {
		return category == null ? PSSTypeCategory.STRUCT : (PSSTypeCategory) visit(category);
	}

	/** PSS 3.1 Section 20.2.3 a) and b): where the const qualifier of a parameter is illegal. */
	private static void checkConstQualifier(PSSParser.Function_parameterContext ctx) {
		if (ctx.is_const == null)
			return;
		String id = ctx.identifier().getText();
		if (ctx.function_parameter_dir() != null)
			PSSMessage.Error("PSS 3.1 Section 20.2.3 (a)", PSSUnsupportedScan.located(ctx.is_const,
					"The const qualifier shall not be used together with a direction modifier: parameter '" + id + "'"));
		if (ctx.ref != null || (ctx.data_type() != null && !plainDataNames(ctx.data_type(), new ArrayList<String>())))
			PSSMessage.Error("PSS 3.1 Section 20.2.3 (b)", PSSUnsupportedScan.located(ctx.is_const,
					"The const qualifier shall not be added on a reference type or a collection of one: parameter '" + id + "'"));
	}

	@Override
	public Object visitFunction_parameter(PSSParser.Function_parameterContext ctx) {
		PSSFunctionParameter param = null;
		String id = ctx.identifier().getText();
		checkConstQualifier(ctx);
		if (ctx.type != null) {
			param = PSSFunctionParameter.newTypeParameter(id);
		} else if (ctx.ref != null) {
			param = PSSFunctionParameter.newRefParameter(refCategory(ctx.ref_type_category()), id);
		} else if (ctx.plain_type_category() != null) {
			visit(ctx.plain_type_category());
			param = PSSFunctionParameter.newStructParameter(id);
		} else {
			PSSFunctionParameterDir dir = null;
			if (ctx.function_parameter_dir() != null)
				dir = PSSFunctionParameterDir.valueOf(ctx.function_parameter_dir().getText());
			PSSModel data_type = ((TypeSpec) visit(ctx.data_type())).model;
			PSSExpression exp = null;
			if (ctx.constant_expression() != null) {
				exp = (PSSExpression) visit(ctx.constant_expression());
			}
			param = PSSFunctionParameter.newPlainDataTypeParameter(dir, data_type, id, exp);
		}
		return ctx.is_const != null ? param.asConst() : param;
	}

	@Override
	public Object visitVarargs_parameter(PSSParser.Varargs_parameterContext ctx) {
		PSSFunctionParameter param = null;
		String id = ctx.identifier().getText();
		if (ctx.type != null) {
			param = PSSFunctionParameter.newVariadicTypeParameter(id);
		} else if (ctx.ref != null) {
			param = PSSFunctionParameter.newVariadicRefParameter(refCategory(ctx.ref_type_category()), id);
		} else if (ctx.plain_type_category() != null) {
			visit(ctx.plain_type_category());
			param = PSSFunctionParameter.newVariadicStructParameter(id);
		} else {
			PSSModel data_type = ((TypeSpec) visit(ctx.data_type())).model;
			param = PSSFunctionParameter.newVariadicDataTypeParameter(data_type, id);
		}
		return param;
	}

	/**
	 * Returns the parameters; with a varargs parameter, only that one, and the const
	 * qualifiers of the parameters before it are checked all the same.
	 */
	@Override
	public Object visitFunction_parameter_list_prototype(PSSParser.Function_parameter_list_prototypeContext ctx) {
		List<PSSFunctionParameter> params = new ArrayList<PSSFunctionParameter>();
		if (ctx.varargs_parameter() == null) {
			for (PSSParser.Function_parameterContext c : ctx.function_parameter())
				params.add((PSSFunctionParameter) visit(c));
		} else {
			for (PSSParser.Function_parameterContext c : ctx.function_parameter())
				checkConstQualifier(c);
			params.add((PSSFunctionParameter) visit(ctx.varargs_parameter()));
		}

		return params;
	}

	@Override
	@SuppressWarnings("unchecked")
	public Object visitFunction_prototype(PSSParser.Function_prototypeContext ctx) {
		PSSFunctionReturnType rt = (PSSFunctionReturnType) visit(ctx.function_return_type());
		String id = ctx.function_identifier().getText();
		List<PSSFunctionParameter> params = (List<PSSFunctionParameter>) visit(ctx.function_parameter_list_prototype());
		return new PSSFunctionPrototype(rt, id, params);
	}

	@Override
	public Object visitFunction_decl(PSSParser.Function_declContext ctx) {
		PSSUnsupportedScan.rejectLrm(ctx);
		boolean pure = ctx.pure != null;
		PSSFunctionPrototype prototype = (PSSFunctionPrototype) visit(ctx.function_prototype());
		PSSFunctionModel f = new PSSFunctionModel(pure, prototype);

		// Check 20.2. A function of the same name in an enclosing scope is
		// a member of another namespace (PSS 3.1 Section 18.3), not a redeclaration; only
		// a derived component, which PSSGen does not support, redeclares one.
		PSSModel m = root.findDeclaration(prototype.getID(), lexical());
		if (m instanceof PSSFunctionModel && root == m.getParent())
			PSSMessage.Error("", "Redeclaring function " + prototype.getID());

		declare(f);
		return f;
	}

	@Override
	public Object visitProcedural_function(PSSParser.Procedural_functionContext ctx) {
		PSSUnsupportedScan.rejectLrm(ctx);
		PSSPlatformQualifier qualifier = null;
		if (ctx.platform_qualifier() != null)
			qualifier = PSSPlatformQualifier.valueOf(ctx.platform_qualifier().getText());
		boolean pure = ctx.pure != null;
		PSSFunctionPrototype prototype = (PSSFunctionPrototype) visit(ctx.function_prototype());
		List<PSSProcStmt> stmts = new ArrayList<PSSProcStmt>();
		PSSScope.Context outer = m_context;
		m_context = PSSScope.Context.FUNCTION_BODY;
		try {
			for (PSSParser.Procedural_stmtContext c : ctx.procedural_stmt()) {
				stmts.add((PSSProcStmt) visit(c));
			}
		} finally {
			m_context = outer;
		}
		PSSFunctionModel f = new PSSFunctionModel(qualifier, pure, prototype, stmts);

		// The declaration of this function in the same namespace, if any. A function of
		// the same name in an enclosing scope is a member of another namespace (PSS 3.1
		// Section 18.3), not a redeclaration; only a derived component, which PSSGen does
		// not support, redeclares one.
		PSSModel m = root.findDeclaration(prototype.getID(), lexical());
		PSSFunctionModel fm = m instanceof PSSFunctionModel && root == m.getParent() ? (PSSFunctionModel) m : null;

		if (fm == null) {
			// This is the first definition
			declare(f);
		} else if (fm.getStatements() == null) {
			// PSS 3.1 Section 20.2: a model holds one definition of a function.
			PSSFunctionModel declared = fm;
			m_type_checks.add(() -> {
				declared.getPrototype().checkConst(prototype);
				declared.getPrototype().checkDefaults(prototype);
			});
			fm.define(stmts);
			// PSS 3.1 Section 20.3.1: the platform qualifier of the definition restricts
			// an unqualified declaration, the only kind PSSGen takes.
			if (qualifier != null)
				fm.restrict(qualifier);
			// The body is written in this lexical scope, which may be another
			// statement of the package than the prototype's (PSS 3.1 Section 20.2).
			fm.setLexical(lexical());
		} else {
			PSSMessage.Error("PSS 3.1 Section 20.2", "Function " + prototype.getID() + " is already defined.");
		}

		return f;
	}

	@Override
	public Object visitCovergroup_declaration(PSSParser.Covergroup_declarationContext ctx) {
		unsupported(ctx);
		return null;
	}

	@Override
	public Object visitTypedef_declaration(PSSParser.Typedef_declarationContext ctx) {
		unsupported(ctx);
		return null;
	}

	@Override
	public Object visitAction_declaration(PSSParser.Action_declarationContext ctx) {
		rejectTemplate(ctx, ctx.template_param_decl_list());
		if (ctx.action_super_spec() != null)
			visit(ctx.action_super_spec());
		String id = ctx.action_identifier().getText();

		PSSActionModel node = new PSSActionModel(id);
		declare(node);
		root = node;

		List<PSSParser.Activity_declarationContext> outer_activities = m_activities;
		List<PSSParser.Target_code_exec_blockContext> outer_bodies = m_bodies;
		m_activities = new ArrayList<PSSParser.Activity_declarationContext>();
		m_bodies = new ArrayList<PSSParser.Target_code_exec_blockContext>();
		for (int i = 0; i < ctx.action_body_item().size(); i++) {
			visit(ctx.action_body_item(i));
		}
		checkCompoundBody(id, m_activities, m_bodies);
		checkActivityLabels(node, m_activities);
		m_activities = outer_activities;
		m_bodies = outer_bodies;

		root = node.getParent();

		return node;
	}

	@Override
	public Object visitFlow_ref_field_declaration(PSSParser.Flow_ref_field_declarationContext ctx) {
		PSSUnsupportedScan.rejectLrm(ctx);
		String direction = ctx.input_or_output().getText();
		String type = ctx.flow_object_type().getText();
		for (int i = 0; i < ctx.object_ref_field().size(); i++) {
			declareFieldId(ctx.object_ref_field(i).identifier().getText());
			m_object_ref_ids.computeIfAbsent(root, r -> new HashSet<String>()).add(ctx.object_ref_field(i).identifier().getText());
			String id = ctx.object_ref_field(i).getText();
			PSSFlowRefModel node = new PSSFlowRefModel(id, direction.equals("output"), type);
			node.setSource(PSSUnsupportedScan.located(ctx, ""), PSSUnsupportedScan.sourceText(ctx));
			root.addFlowRef(node);
		}
		return null;
	}

	@Override
	public Object visitResource_ref_field_declaration(PSSParser.Resource_ref_field_declarationContext ctx) {
		PSSUnsupportedScan.rejectLrm(ctx);
		for (int i = 0; i < ctx.object_ref_field().size(); i++) {
			declareFieldId(ctx.object_ref_field(i).identifier().getText());
			m_object_ref_ids.computeIfAbsent(root, r -> new HashSet<String>()).add(ctx.object_ref_field(i).identifier().getText());
		}
		return visitChildren(ctx);
	}

	@Override
	public Object visitStruct_declaration(PSSParser.Struct_declarationContext ctx) {
		rejectTemplate(ctx, ctx.template_param_decl_list());
		if (ctx.struct_super_spec() != null)
			visit(ctx.struct_super_spec());
		PSSStructKind kind = (PSSStructKind) visit(ctx.struct_kind());
		String id = ctx.struct_identifier().getText();

		PSSStructModel node = new PSSStructModel(kind, id);
		declare(node);
		root = node;

		for (int i = 0; i < ctx.struct_body_item().size(); i++) {
			visit(ctx.struct_body_item(i));
		}

		root = node.getParent();

		return node;
	}

	@Override
	public Object visitExec_block(PSSParser.Exec_blockContext ctx) {
		PSSUnsupportedScan.rejectLrm(ctx);
		rejectExecInit(ctx.exec_kind(), ctx);
		rejectExecForm(ctx.exec_kind(), ctx);
		PSSExecKind kind = PSSExecKind.valueOf(ctx.exec_kind().getText());

		PSSExecBlock block = new PSSExecBlock(kind);

		PSSScope.Context outer = m_context;
		m_context = PSSScope.Context.EXEC_BLOCK;
		m_in_pre_solve = kind == PSSExecKind.pre_solve;
		try {
			for (int i = 0; i < ctx.procedural_stmt().size(); i++) {
				PSSProcStmt stmt = (PSSProcStmt) visit(ctx.procedural_stmt(i));
				block.addStmt(stmt);
			}
		} finally {
			m_context = outer;
			m_in_pre_solve = false;
		}

		// The scan does not report a procedural exec body of an action, so that a construct
		// in it keeps its own scan message; the body is reported after its statements, so
		// that an error the visitor raises in them comes first.
		if (kind == PSSExecKind.body && root instanceof PSSActionModel)
			PSSMessage.Error("UNSUPPORTED", PSSUnsupportedScan.lrmMessage(ctx, PSSUnsupportedScan.PROCEDURAL_BODY));
		root.addExecBlock(block);

		return block;

	}

	/**
	 * Stops with a PSS-ERROR when kind is init, which the grammar matches only for this
	 * message: PSS 3.1 has no exec init (Section 20.1.1).
	 */
	private static void rejectExecInit(PSSParser.Exec_kindContext kind, ParserRuleContext block) {
		if (kind.ID() != null)
			PSSMessage.Error("PSS 3.1 Section 20.1.1", PSSUnsupportedScan.located(block,
				"exec init is not a PSS 3.1 exec kind; use exec init_up: '" + block.getText() + "'"));
	}

	/**
	 * Stops with a PSS-ERROR when block, in any type, has a form that its kind may not
	 * take: header and declaration blocks are only target templates (PSS 3.1 Section
	 * 20.1.2), and a target template is only of a target exec kind, never of a solve exec
	 * kind (Section 20.5).
	 */
	private static void rejectExecForm(PSSParser.Exec_kindContext kind, ParserRuleContext block) {
		if (!PSSUnsupportedScan.isIllegalExecForm(kind.getText(), block))
			return;
		if (!(block instanceof PSSParser.Target_code_exec_blockContext))
			PSSMessage.Error("PSS 3.1 Section 20.1.2", PSSUnsupportedScan.located(block,
				"exec header and declaration blocks shall only be specified as target code templates: '"
				+ block.getText() + "'"));
		PSSMessage.Error("PSS 3.1 Section 20.5", PSSUnsupportedScan.located(block,
				"A target-template exec block shall be of a target exec kind (body, run_start, run_end, header, "
				+ "declaration): '" + block.getText() + "'"));
	}

	// Type inheritance (LRM 3.1 17.1) is not modeled: a derived type would silently miss
	// the fields, constraints, exec blocks and activity of its base type.
	@Override
	public Object visitComponent_super_spec(PSSParser.Component_super_specContext ctx) {
		unsupported(ctx);
		return null;
	}

	@Override
	public Object visitAction_super_spec(PSSParser.Action_super_specContext ctx) {
		unsupported(ctx);
		return null;
	}

	@Override
	public Object visitStruct_super_spec(PSSParser.Struct_super_specContext ctx) {
		unsupported(ctx);
		return null;
	}

	// An abstract action is only usable as a base type, and may not be traversed.
	@Override
	public Object visitAbstract_action_declaration(PSSParser.Abstract_action_declarationContext ctx) {
		unsupported(ctx);
		return null;
	}

	@Override
	public Object visitExec_super_stmt(PSSParser.Exec_super_stmtContext ctx) {
		if (PSSUnsupportedScan.inFunctionBody(ctx))
			PSSMessage.Error("PSS 3.1 Section 20.1.4.2", PSSUnsupportedScan.located(ctx,
				"The \"super;\" statement shall not be allowed in function bodies: '" + ctx.getText() + "'"));
		PSSUnsupportedScan.rejectLrm(ctx);
		return null;
	}

	// An annotation (PSS 3.1 Section 7.13) is disregarded: the statement it precedes
	// stands for both.
	@Override
	public Object visitProcedural_stmt(PSSParser.Procedural_stmtContext ctx) {
		if (ctx.procedural_stmt() != null) {
			visit(ctx.annotation_usage());
			return visit(ctx.procedural_stmt());
		}
		if (ctx.stmt_terminator() != null)
			return new PSSEmptyProcStmt();
		Object stmt = visitChildren(ctx);
		if (stmt instanceof PSSProcStmt)
			((PSSProcStmt) stmt).setWhere(PSSUnsupportedScan.located(ctx, ""));
		return stmt;
	}

	@Override
	public Object visitProcedural_assignment_stmt(PSSParser.Procedural_assignment_stmtContext ctx) {

		PSSRefPathExpression ref_exp = (PSSRefPathExpression) visit(ctx.ref_path());

		String op = ctx.assign_op().getText();

		PSSExpression expression = (PSSExpression) visit(ctx.expression());

		return new PSSAssignProcStmt(ref_exp, op, expression);
	}

	@Override
	public Object visitProcedural_sequence_block_stmt(PSSParser.Procedural_sequence_block_stmtContext ctx) {
		PSSSequenceProcStmt sequence_stmt = new PSSSequenceProcStmt();

		for (int i = 0; i < ctx.procedural_stmt().size(); i++) {
			PSSProcStmt stmt = (PSSProcStmt) visit(ctx.procedural_stmt(i));
			sequence_stmt.add(stmt);
		}
		return sequence_stmt;
	}

	@Override
	public Object visitData_type(PSSParser.Data_typeContext ctx) {
		if (ctx.scalar_data_type() != null) {
			return visit(ctx.scalar_data_type());
		} else if (ctx.collection_type() != null) {
			return visit(ctx.collection_type());
		} else if (ctx.reference_type() != null) {
			PSSDataTypeModel entity = new PSSDataTypeModel(root,
					ctx.reference_type().entity_type_identifier().getText(), lexical());
			annotationAsDataType(typeIdentifier(ctx.reference_type().entity_type_identifier()));
			referenceType(ctx, entity);
			return new TypeSpec(new PSSEntityRefModel(entity));
		} else {
			rejectTemplateInstances(ctx.type_identifier().type_identifier_elem());
			annotationAsDataType(ctx.type_identifier());
			String text = ctx.type_identifier().getText();
			return new TypeSpec(new PSSDataTypeModel(root, text, lexical()));
		}
	}

	@Override
	public Object visitScalar_data_type(PSSParser.Scalar_data_typeContext ctx) {
		if (ctx.chandle_type() != null) {
			unsupported(ctx);
			return null;
		} else if (ctx.integer_type() != null) {
			return visit(ctx.integer_type());
		} else if (ctx.string_type() != null) {
			return visit(ctx.string_type());
		} else if (ctx.bool_type() != null) {
			return visit(ctx.bool_type());
		} else if (ctx.float_type() != null) {
			return new TypeSpec(new PSSFloatTypeModel(root, ctx.getText(),
				PSSUnsupportedScan.lrmMessage(ctx, PSSUnsupportedScan.FLOAT_TYPE)));
		} else {
			if (ctx.enum_type().domain_open_range_list() != null) {
				unsupported(ctx.enum_type());
			}
			annotationAsDataType(ctx.enum_type().enum_type_identifier().type_identifier());
			String text = ctx.enum_type().getText();
			return new TypeSpec(new PSSDataTypeModel(root, text, lexical()));
		}
	}

	@Override
	public Object visitArray_type(PSSParser.Array_typeContext ctx) {
		TypeSpec elem = (TypeSpec) visit(ctx.data_type());
		PSSModel data_model = elem.model;

		PSSExpression size_exp = (PSSExpression) visit(ctx.array_size_expression());
		rejectArraySize(typeOwner(ctx), ctx.array_size_expression(), size_exp, "'" + PSSUnsupportedScan.sourceText(ctx) + "'");
		if (data_model instanceof PSSDataTypeModel)
			templateArrayElement(ctx, (PSSDataTypeModel) data_model);

		TypeSpec type = new TypeSpec(new PSSArrayModel(data_model, size_exp));
		if (elem.hasDomain())
			type.element = ctx.data_type();
		return type;
	}

	/**
	 * Stops with a PSS-ERROR on an array size that is built of literals and operators only
	 * and is no integer, such as a string, a Boolean or a value list literal: the size of
	 * an array is its number of elements (PSS 3.1 Section 7.9.2). Such a size has its
	 * value without a context (PSSLiterals), and the value tells: 'true + 1' is the
	 * integer 2. A size without a value is the error when its type is no integer type,
	 * as for '1 + "a"'; an integer expression without a value, such as a division by
	 * zero, is reported where the array is used. Any other size has its value only there
	 * (PSSArrayModel.hasNamedSize) and is not checked: one that names something, and one
	 * with a left shift, a power operator or a cast of an operand that is no literal.
	 *
	 * @param owner the construct that holds the array: the message starts with its place and quotes it
	 * @param size  the size as the source writes it
	 * @param exp   the size
	 * @param array the array for the message, its type or its name, in quotes
	 */
	private static void rejectArraySize(ParserRuleContext owner, ParserRuleContext size, PSSExpression exp, String array) {
		if (!PSSLiterals.only(exp))
			return;
		boolean integer;
		try {
			integer = PSSTyped.value(exp, null) instanceof PSSIntVal;
		} catch (RuntimeException e) {
			integer = exp.selfType(null).isInt();
		}
		if (integer)
			return;
		PSSMessage.Error("PSS 3.1 Section 7.9.2", PSSUnsupportedScan.located(owner,
			"The size '" + PSSUnsupportedScan.sourceText(size) + "' of " + array
			+ " is not an integer; the size of an array is an integer constant expression: '"
			+ PSSUnsupportedScan.sourceText(owner) + "'"));
	}

	@Override
	public Object visitList_type(PSSParser.List_typeContext ctx) {
		TypeSpec elem = (TypeSpec) visit(ctx.data_type());
		PSSModel data_model = elem.model;

		TypeSpec type = new TypeSpec(new PSSListModel(data_model));
		if (elem.hasDomain())
			type.element = ctx.data_type();
		return type;
	}

	@Override
	public Object visitMap_type(PSSParser.Map_typeContext ctx) {
		TypeSpec key = (TypeSpec) visit(ctx.data_type(0));
		TypeSpec val = (TypeSpec) visit(ctx.data_type(1));

		TypeSpec type = new TypeSpec(new PSSMapModel(key.model, val.model));
		if (key.hasDomain())
			type.key = ctx.data_type(0);
		if (val.hasDomain())
			type.element = ctx.data_type(1);
		return type;
	}

	@Override
	public Object visitSet_type(PSSParser.Set_typeContext ctx) {
		TypeSpec elem = (TypeSpec) visit(ctx.data_type());
		TypeSpec type = new TypeSpec(new PSSSetModel(elem.model));
		if (elem.hasDomain())
			type.element = ctx.data_type();
		return type;
	}

	@Override
	public Object visitInteger_type(PSSParser.Integer_typeContext ctx) {
		String integer_atom_type = ctx.integer_atom_type().getText();
		boolean sign = integer_atom_type.equals("int");

		if (ctx.number() != null)
			rejectTwoBoundWidth(ctx);
		PSSUnsupportedScan.rejectLrm(ctx);
		TypeSpec domain = ctx.domain_open_range_list() == null ? null
			: (TypeSpec) visit(ctx.domain_open_range_list());

		// PSS 3.1 Section 7.2.1 c): the width is a constant expression with a positive
		// integer value
		int width;
		PSSParser.Constant_expressionContext width_ctx = ctx.constant_expression();
		if (width_ctx == null) {
			width = sign ? PSSIntModel.INT_SIZE : PSSIntModel.DEFAULT_BIT_SIZE;
		} else if (PSSUnsupportedScan.isPlainDecimal(width_ctx.getText())) {
			width = checkedWidth(ctx, new PSSIntVal(new BigInteger(width_ctx.getText())));
		} else {
			PSSExpression exp = (PSSExpression) visit(width_ctx);
			if (!PSSLiterals.only(exp))
				return namedWidth(ctx, exp, sign, domain);
			width = checkedWidth(ctx, widthValue(ctx, exp, null, null));
		}
		return integerType(ctx, width, sign, domain);
	}

	/**
	 * The integer type of ctx with the bit size width, and its domain: PSS 3.1 Section
	 * 7.2.1 d) gives a type whose domain has no 0 the default value of the domain, from
	 * the items as written, before an open end becomes the bound of the type.
	 */
	private TypeSpec integerType(PSSParser.Integer_typeContext ctx, int width, boolean sign, TypeSpec domain) {
		// in [0,1,2]	// domain_open_range_value,domain_open_range_value,domain_open_range_value
		// in [0..2]	// constant_expression..constant_expression
		// in [0..]		// constant_expression..
		// in [..2]		// ..constant_expression
		if (domain == null)
			return new TypeSpec(new PSSIntModel(width, sign));
		BigInteger initial = PSSDomainBoundExpression.smallestWithoutZero(domain.ranges,
			domain.open_ended, width, sign);
		if ((domain.ranges != null ? 1 : 0) + domain.open_ended.size() > 1)
			domain = closedDomain(ctx.domain_open_range_list(), width, sign);
		return new TypeSpec(new PSSIntModel(width, sign, initial), domain.ranges, domain.open_ended);
	}

	/**
	 * The integer type of ctx whose width exp names a constant, such as int[cfg.xlen+1] or
	 * bit[p::N]. A name resolves only once every declaration of the model is known, so
	 * the width is evaluated when it is first read, at the latest by resolveWidths. The
	 * name resolves in the type or package that holds the declaration and in those
	 * around it, as a name in the initializer of a static constant does (PSS 3.1 Sections
	 * 8.2, 18.3). What depends on the width, the default value and the closed ranges of a
	 * domain, is set then; the range list of a domain is filled in place, as the
	 * constraints of the field already hold it.
	 */
	private TypeSpec namedWidth(PSSParser.Integer_typeContext ctx, PSSExpression exp, boolean sign, TypeSpec domain) {
		PSSModel scope = root;
		PSSLexicalScope lex = lexical();
		List<String> fields = fieldNames(ctx.constant_expression());
		boolean closed = domain != null && (domain.ranges != null ? 1 : 0) + domain.open_ended.size() > 1;
		PSSOpenRangeListExpression ranges = closed ? new PSSOpenRangeListExpression() : null;
		TypeSpec written = domain;
		PSSIntModel model = new PSSIntModel(ctx.integer_atom_type().getText() + "[" + ctx.constant_expression().getText() + "]",
			sign, type -> {
				Set<String> plain = m_plain_field_ids.get(scope);
				for (String name : fields) {
					if (plain != null && plain.contains(name))
						PSSMessage.Error("PSS 3.1 Section 7.2.1", PSSUnsupportedScan.located(typeOwner(ctx), "The width of '"
							+ widthText(ctx) + "' reads the field '" + name + "' of '" + scope.getId()
							+ "'; a width is a constant expression: '" + PSSUnsupportedScan.sourceText(typeOwner(ctx)) + "'"));
				}
				int width = checkedWidth(ctx, widthValue(ctx, exp, scope, lex));
				if (written != null) {
					type.setInitial(PSSDomainBoundExpression.smallestWithoutZero(written.ranges, written.open_ended, width, sign));
					if (ranges != null) {
						for (PSSOpenRangeValueExpression v : closedDomain(ctx.domain_open_range_list(), width, sign).ranges.getList())
							ranges.addOpenRangeValueExpression(v);
					}
				}
				return width;
			});
		m_widths.add(model);
		if (domain == null)
			return new TypeSpec(model);
		if (closed)
			return new TypeSpec(model, ranges, Collections.<PSSExpression>emptyList());
		return new TypeSpec(model, domain.ranges, domain.open_ended);
	}

	/** the integer types whose width names a constant, for resolveWidths */
	private final List<PSSIntModel> m_widths = new ArrayList<PSSIntModel>();

	/** the run whose constants the widths of m_widths read; null before resolveWidths */
	private PSSRun m_width_run;

	/** the enums with an item whose value names a declaration, for resolveWidths */
	private final Set<PSSEnumModel> m_enums = new LinkedHashSet<PSSEnumModel>();

	/** the checks that compare types, run by resolveWidths once every width is known */
	private final List<Runnable> m_type_checks = new ArrayList<Runnable>();

	/**
	 * Evaluates every width that names a constant, once every declaration of the model is
	 * known, and stops at the first that has no value: a width is read wherever the type
	 * is used, and an error there would not name the declaration. Then runs the checks
	 * that compare types (m_type_checks), which read the widths.
	 *
	 * @param run the run whose static constants the widths read
	 */
	public void resolveWidths(PSSRun run) {
		m_width_run = run;
		for (PSSEnumModel model : m_enums)
			model.resolveItems();
		for (PSSIntModel model : m_widths)
			model.resolveWidth();
		for (Runnable check : m_type_checks)
			check.run();
	}

	/**
	 * The value of the width exp of type, evaluated as a self-determined expression (PSS
	 * 3.1 Section 8.7.1) in scope, the type or package that holds the declaration; a
	 * width of literals and operators only has no scope. The width is evaluated as the
	 * initializer of a static constant is, so a call names a pure function of the scope
	 * or of those around it and the run draws no random value (PSS 3.1 Section 8.2). An
	 * error is given the location of the construct that holds the type. The names of
	 * the width are written in the lexical scope lex.
	 */
	private PSSVal widthValue(PSSParser.Integer_typeContext type, PSSExpression exp, PSSModel scope, PSSLexicalScope lex) {
		String text = widthText(type);
		try {
			if (scope == null)
				return PSSTyped.value(exp, null);
			return asConstant(text, scope, lex, context -> PSSTyped.value(exp, context));
		} catch (PSSException e) {
			throw e.withDetail(" (while evaluating the width of '" + text + "')")
				.at(PSSUnsupportedScan.located(typeOwner(type), ""));
		}
	}

	/**
	 * The value of the enum item ctx whose value exp names a declaration, evaluated in
	 * scope, the type or package that holds the enum, as the source of an assignment to
	 * int (PSS 3.1 Section 7.5.1) and as the initializer of a static constant is (8.2).
	 * The names of the value are written in the lexical scope lex.
	 */
	private PSSVal enumItemValue(PSSParser.Enum_itemContext ctx, PSSExpression exp, PSSModel scope, PSSLexicalScope lex) {
		String text = PSSUnsupportedScan.sourceText(ctx);
		try {
			return asConstant(text, scope, lex, context -> PSSTyped.enumItem(exp, context));
		} catch (PSSException e) {
			throw e.withDetail(" (while evaluating the enum item '" + text + "')")
				.at(PSSUnsupportedScan.located(ctx, ""));
		}
	}

	/**
	 * Evaluates a constant expression of the declaration text in scope, as the
	 * initializer of a static constant is: in the run's frame of a constant, so that a
	 * call names a pure function and a constant that reads itself is an error (PSS 3.1
	 * Section 8.2). Its names are written in the lexical scope lex.
	 */
	private PSSVal asConstant(String text, PSSModel scope, PSSLexicalScope lex,
			java.util.function.Function<PSSNamespaceInst, PSSVal> eval) {
		PSSNamespaceInst context = new PSSNamespaceInst("", scope);
		context.setLexicalScope(lex);
		context.setConstDecl(text);
		if (m_width_run == null)
			return eval.apply(context);
		context.setRun(m_width_run);
		m_width_run.enterConst(text, text);
		try {
			return eval.apply(context);
		} finally {
			m_width_run.leaveConst();
		}
	}

	/**
	 * The names that start the paths in a width, as checkDomainBounds takes them: a name
	 * that the type holding the declaration declares as a field that is not a static
	 * constant makes the width no constant expression.
	 */
	private static List<String> fieldNames(ParserRuleContext width) {
		List<String> names = new ArrayList<String>();
		List<PSSParser.Ref_pathContext> paths = new ArrayList<PSSParser.Ref_pathContext>();
		collect(width, PSSParser.Ref_pathContext.class, paths);
		for (PSSParser.Ref_pathContext path : paths) {
			PSSParser.Member_path_elemContext head = firstName(path);
			if (head != null)
				names.add(head.path_identifier().getText());
		}
		return names;
	}

	/** The type of ctx up to its width, as the source writes it, e.g. "bit[2 + 2]". */
	private static String widthText(PSSParser.Integer_typeContext ctx) {
		return ctx.integer_atom_type().getText() + "[" + PSSUnsupportedScan.sourceText(ctx.constant_expression()) + "]";
	}

	/**
	 * The width value of type as a bit size. PSS 3.1 Section 7.2.1 c): a width is a
	 * constant positive integer value; a value of another type, zero or a negative value
	 * stops with a PSS-ERROR, and so does a width larger than PSSNumber.MAX_SIZE, which
	 * Section 7.2.1 does not bound: PSSGen takes the largest size of a sized number
	 * (Section 4.6.1), so that a number can give every bit of a field. The message quotes
	 * the construct that holds the type.
	 */
	private static int checkedWidth(PSSParser.Integer_typeContext type, PSSVal value) {
		ParserRuleContext owner = typeOwner(type);
		String text = widthText(type);
		if (!(value instanceof PSSIntVal))
			PSSMessage.Error("PSS 3.1 Section 7.2.1", PSSUnsupportedScan.located(owner,
				"The width of '" + text + "' is not an integer; a width is a constant positive integer value: '"
				+ PSSUnsupportedScan.sourceText(owner) + "'"));
		BigInteger width = value.toBigInteger();
		if (width.signum() <= 0)
			PSSMessage.Error("PSS 3.1 Section 7.2.1", PSSUnsupportedScan.located(owner,
				"The width of '" + text + "' is " + (width.signum() == 0 ? "zero" : width.toString())
				+ "; a width is a constant positive integer value: '" + PSSUnsupportedScan.sourceText(owner) + "'"));
		if (width.compareTo(BigInteger.valueOf(PSSNumber.MAX_SIZE)) > 0)
			PSSMessage.Error("PSS 3.1 Section 7.2.1", PSSUnsupportedScan.located(owner,
				"The width " + width + " of '" + text + "' is larger than " + PSSNumber.MAX_SIZE
				+ ", the largest width PSSGen takes: '" + PSSUnsupportedScan.sourceText(owner) + "'"));
		return width.intValue();
	}

	/**
	 * Stops with a PSS-ERROR on the two-bound width of type, bit[msb:lsb], which PSS 3.1
	 * removed (Section 7.2.1, Syntax 9). The message names the single-bound width to
	 * write, singleBoundWidth, and quotes the construct that holds the type as the source
	 * writes it (PSSUnsupportedScan.sourceText).
	 */
	private static void rejectTwoBoundWidth(PSSParser.Integer_typeContext type) {
		String atom = type.integer_atom_type().getText();
		String msb = type.constant_expression().getText();
		String lsb = type.number().getText();
		ParserRuleContext owner = typeOwner(type);
		PSSMessage.Error("PSS 3.1 Section 7.2.1", PSSUnsupportedScan.located(owner,
			"The two-bound width '" + atom + "[" + msb + ":" + lsb + "]' was removed in PSS 3.1; write the single-bound width '"
			+ atom + "[" + singleBoundWidth(type.constant_expression().expression(), type.number()) + "]': '"
			+ PSSUnsupportedScan.sourceText(owner) + "'"));
	}

	/**
	 * The single-bound width of the two-bound width [msb:lsb], as text: |msb - lsb| + 1 as
	 * a decimal number when both bounds are integer numbers; with lsb 0, E for an msb
	 * written E-1 and E+1 for any other msb E; else E-lsb+1. E is parenthesized when its
	 * operator binds less tightly than '+' (PSS 3.1 Section 8.4.1, Table 11).
	 */
	static String singleBoundWidth(PSSParser.ExpressionContext msb, PSSParser.NumberContext lsb) {
		String e = msb.getText();
		BigInteger hi = numberValue(msb);
		PSSVal lsb_val = integerNumber(lsb);
		BigInteger lo = lsb_val == null ? null : lsb_val.toBigInteger();
		if (hi != null && lo != null)
			return hi.subtract(lo).abs().add(BigInteger.ONE).toString();
		boolean zero = lo != null && lo.signum() == 0;
		if (zero && msb.binary_operator_precedence5() != null && msb.binary_operator_precedence5().getText().equals("-")
				&& BigInteger.ONE.equals(numberValue(msb.expression(1))))
			return msb.expression(0).getText();
		if (bindsLessThanAdd(msb))
			e = "(" + e + ")";
		return zero ? e + "+1" : e + "-" + lsb.getText() + "+1";
	}

	/** The value of e when it is an integer number, else null. */
	private static BigInteger numberValue(PSSParser.ExpressionContext e) {
		if (e.unary_operator() != null || e.primary() == null || e.primary().number() == null)
			return null;
		PSSVal val = integerNumber(e.primary().number());
		return val == null ? null : val.toBigInteger();
	}

	/**
	 * True when the top-level operator of e binds less tightly than '+': a shift,
	 * relational, 'in', equality, bitwise, logical or conditional operator.
	 */
	private static boolean bindsLessThanAdd(PSSParser.ExpressionContext e) {
		return e.binary_operator_precedence6() != null || e.binary_operator_precedence7() != null
			|| e.getChildCount() > 2 && (e.getChild(1).getText().equals("in") || e.getChild(1).getText().equals("?"))
			|| e.binary_operator_precedence8() != null || e.binary_operator_precedence9() != null
			|| e.binary_operator_precedence10() != null || e.binary_operator_precedence11() != null
			|| e.binary_operator_precedence12() != null || e.binary_operator_precedence13() != null;
	}

	/**
	 * The construct that holds type, for a message: the nearest enclosing rule that is not
	 * part of a data type, e.g. a cast or a function prototype, and for a data
	 * declaration the field declaration around it with its qualifiers ('rand', 'const').
	 */
	private static ParserRuleContext typeOwner(ParserRuleContext type) {
		ParserRuleContext c = type.getParent();
		while (c instanceof PSSParser.Data_typeContext || c instanceof PSSParser.Scalar_data_typeContext
				|| c instanceof PSSParser.Casting_typeContext || c instanceof PSSParser.Collection_typeContext
				|| c instanceof PSSParser.Array_typeContext || c instanceof PSSParser.List_typeContext
				|| c instanceof PSSParser.Map_typeContext || c instanceof PSSParser.Set_typeContext
				|| c instanceof PSSParser.Function_return_typeContext)
			c = c.getParent();
		if (c instanceof PSSParser.Data_declarationContext && c.getParent() != null)
			c = c.getParent();
		return c;
	}

	/** Returns the domain of an integer type, as a {@link TypeSpec} without a model. */
	@Override
	public Object visitDomain_open_range_list(PSSParser.Domain_open_range_listContext ctx) {
		PSSOpenRangeListExpression open_range_list = new PSSOpenRangeListExpression();
		List<PSSExpression> open_ended = new ArrayList<PSSExpression>();
		boolean ranges = false;
		for (int i = 0; i < ctx.domain_open_range_value().size(); i++) {
			PSSExpression item = (PSSExpression) visit(ctx.domain_open_range_value(i));
			// visitDomain_open_range_value builds a range or single value of every item
			// that is not open-ended
			if (item instanceof PSSOpenRangeValueExpression) {
				open_range_list.addOpenRangeValueExpression((PSSOpenRangeValueExpression)item);
				ranges = true;
			} else {
				open_ended.add(0, item);
			}
		}
		return new TypeSpec(null, ranges ? open_range_list : null, open_ended);
	}

	/**
	 * PSS 3.1 Section 7.2.1 d): a domain is the union of its items. For a domain that
	 * mixes an open-ended item with other items, each open-ended item becomes the closed
	 * range up to the bound of the type, so that a single 'in' holds the whole union.
	 */
	private TypeSpec closedDomain(PSSParser.Domain_open_range_listContext ctx, int width, boolean sign) {
		PSSVal type_range = PSSRangeVal.getIntRangeVal(width, sign);
		PSSOpenRangeListExpression open_range_list = new PSSOpenRangeListExpression();
		for (PSSParser.Domain_open_range_valueContext value : ctx.domain_open_range_value()) {
			PSSExpression item = (PSSExpression) visit(value);
			if (item instanceof PSSOpenRangeValueExpression) {
				open_range_list.addOpenRangeValueExpression((PSSOpenRangeValueExpression) item);
			} else {
				PSSExpression bound = bound(value.constant_expression(0));
				if (item instanceof PSSLessEqualExpression)
					open_range_list.addOpenRangeValueExpression(
						new PSSOpenRangeValueExpression(new PSSPrimaryExpression(type_range.getMin()), bound));
				else
					open_range_list.addOpenRangeValueExpression(
						new PSSOpenRangeValueExpression(bound, new PSSPrimaryExpression(type_range.getMax())));
			}
		}
		return new TypeSpec(null, open_range_list, Collections.<PSSExpression>emptyList());
	}

	/**
	 * PSS 3.1 Section 7.2.1 Syntax 9: an item of a domain is a single value, a range, or
	 * a range that is open at one end. A single value and a range are returned as a
	 * {@link PSSOpenRangeValueExpression}, an open-ended item as a comparison without a
	 * left operand.
	 */
	@Override
	public Object visitDomain_open_range_value(PSSParser.Domain_open_range_valueContext ctx) {
		if (ctx.RANGE().size() == 0 && ctx.constant_expression().size() == 1) {	// constant_expression
			return new PSSOpenRangeValueExpression(bound(ctx.constant_expression(0)));
		}
		if (ctx.RANGE().size() != 1 || ctx.constant_expression().size() == 0) {
			unsupported(ctx);
		}

		Token exp_node			= ctx.constant_expression(0).getStop();
		TerminalNode range_node = ctx.RANGE(0);
		int exp_position		= exp_node.getTokenIndex();
		int range_position		= range_node.getSymbol().getTokenIndex();

		if (ctx.constant_expression().size() == 2) {	// constant_expression '..' constant_expression
			PSSExpression begin = bound(ctx.constant_expression(0));
			PSSExpression end = bound(ctx.constant_expression(1));
			return new PSSOpenRangeValueExpression(begin, end);
		} else if (range_position < exp_position) {	// '..' constant_expression
			PSSExpression end = bound(ctx.constant_expression(0));
			return new PSSLessEqualExpression(null, end);
		} else {	// constant_expression '..'
			PSSExpression begin = bound(ctx.constant_expression(0));
			return new PSSGreaterEqualExpression(null, begin);
		}
	}

	/**
	 * PSS 3.1 Section 7.2.1 d): a value or range bound of a domain, evaluated as a
	 * self-determined expression (see PSSDomainBoundExpression.of).
	 */
	private PSSExpression bound(PSSParser.Constant_expressionContext ctx) {
		return PSSDomainBoundExpression.of((PSSExpression) visit(ctx));
	}

	@Override
	public Object visitString_type(PSSParser.String_typeContext ctx) {
		if (ctx.string_literal().size() != 0) {
			unsupported(ctx);
		}
		return new TypeSpec(m_string_type);
	}

	@Override
	public Object visitBool_type(PSSParser.Bool_typeContext ctx) {
		return new TypeSpec(m_bool_type);
	}

	@Override
	public Object visitProcedural_data_declaration(PSSParser.Procedural_data_declarationContext ctx) {
		PSSModel type = ((TypeSpec) visit(ctx.data_type())).model;

		PSSDataDeclProcStmt data_decl = new PSSDataDeclProcStmt(type);
		for (int i = 0; i < ctx.procedural_data_instantiation().size(); i++) {
			PSSParser.Procedural_data_instantiationContext ctx_data_inst = ctx.procedural_data_instantiation(i);

			String id = ctx_data_inst.identifier().getText();
			PSSUnsupportedScan.rejectLrm(ctx_data_inst);

            PSSExpression array_dim = null;
            if (!ctx_data_inst.array_dim().isEmpty()) {
                array_dim = (PSSExpression) visit(ctx_data_inst.array_dim(0).constant_expression());
                rejectArraySize(ctx, ctx_data_inst.array_dim(0).constant_expression(), array_dim, "the array '" + id + "'");
            }

			PSSExpression expression = null;
			if (ctx_data_inst.expression() != null) {
				expression = (PSSExpression) visit(ctx_data_inst.expression());
			}

			PSSDataInstProcStmt stmt = new PSSDataInstProcStmt(id, array_dim, expression);
			data_decl.addInst(stmt);

		}
		return data_decl;
	}

	@Override
	public Object visitProcedural_void_function_call_stmt(PSSParser.Procedural_void_function_call_stmtContext ctx) {
		PSSExpression func = (PSSExpression) visit(ctx.function_call());
		if (!(func instanceof PSSFunctionCallExpression))
			PSSMessage.Fatal("Return type of function_call is not PSSFunctionCallExpression.");
		return new PSSVoidFunctionCallProcStmt((PSSFunctionCallExpression) func);
	}

	@Override
	public Object visitProcedural_return_stmt(PSSParser.Procedural_return_stmtContext ctx) {
		PSSExpression exp = null;
		if (ctx.expression() != null) {
			exp = (PSSExpression) visit(ctx.expression());
		}
		return new PSSReturnProcStmt(exp);
	}

	@Override
	public Object visitProcedural_repeat_stmt(PSSParser.Procedural_repeat_stmtContext ctx) {
        String index_id = null;
        if (ctx.index_identifier() != null)
            index_id = ctx.index_identifier().getText();

		PSSExpression cond = (PSSExpression) visit(ctx.expression());

		PSSProcStmt stmt = (PSSProcStmt) visit(ctx.procedural_stmt());

		return new PSSRepeatProcStmt(index_id, cond, stmt, PSSUnsupportedScan.located(ctx.expression(), ""));
	}

	@Override
	public Object visitProcedural_repeat_while_stmt(PSSParser.Procedural_repeat_while_stmtContext ctx) {
		PSSExpression cond = (PSSExpression) visit(ctx.expression());

		PSSProcStmt stmt = (PSSProcStmt) visit(ctx.procedural_stmt());

		return new PSSRepeatWhileProcStmt(cond, stmt);
	}

	@Override
	public Object visitProcedural_while_stmt(PSSParser.Procedural_while_stmtContext ctx) {
		PSSExpression cond = (PSSExpression) visit(ctx.expression());

		PSSProcStmt stmt = (PSSProcStmt) visit(ctx.procedural_stmt());

		return new PSSWhileProcStmt(cond, stmt);
	}

	/**
	 * The index identifier that the last path element of collection took as its last
	 * bracket group (PSSUnsupportedScan.foreachIndex), or null. The visitor of that
	 * element keeps the other bracket groups as its subscripts.
	 */
	private static String foreachIndex(PSSParser.ExpressionContext collection) {
		for (ParseTree t : Trees.findAllRuleNodes(collection, PSSParser.RULE_member_path_elem)) {
			PSSParser.ExpressionContext index = PSSUnsupportedScan.foreachIndex((PSSParser.Member_path_elemContext) t);
			if (index != null)
				return index.getText();
		}
		return null;
	}

	private String separate_index(PSSExpression exp) {
		if (!(exp instanceof PSSRefPathExpression))
			return null;

		PSSRefPathExpression e = (PSSRefPathExpression) exp;

		if (e.getBitSliceFrom() != null || e.getBitSliceTo() != null)
			return null;

		// Find the last member path element
		PSSMemberPathElemExpression me = e.getRefPath();
		while (me.getChild() != null)
			me = me.getChild();

		String index = null;
		if (me.indexCount() == 1 && me.lastIndex() instanceof PSSRefPathExpression) {
			PSSRefPathExpression index_exp = (PSSRefPathExpression) me.lastIndex();
			if ((index_exp.getTypeIdentifierElems() == null || index_exp.getTypeIdentifierElems().equals(""))
					&& index_exp.getBitSliceFrom() == null
					&& index_exp.getBitSliceTo() == null
					&& index_exp.getRefPath().getChild() == null) {
				index = index_exp.getText();
				me.dropLastIndex();
			}
		}

		return index;
	}

	@Override
	public Object visitProcedural_foreach_stmt(PSSParser.Procedural_foreach_stmtContext ctx) {
		String iterator_id = null;
		PSSExpression exp = null;
		PSSProcStmt stmt = null;
		String index_id = null;
		if (ctx.iterator_identifier() != null)
			iterator_id = ctx.iterator_identifier().getText();
		exp = (PSSExpression) visit(ctx.expression());
		if (ctx.index_identifier() != null)
			index_id = ctx.index_identifier().getText();
		stmt = (PSSProcStmt) visit(ctx.procedural_stmt());

		if (index_id == null)
			index_id = foreachIndex(ctx.expression());
		/* try to separate index_identifier due to grammar ambiguity */
		if (index_id == null)
			index_id = separate_index(exp);

		return new PSSForeachProcStmt(iterator_id, exp, index_id, stmt);
	}

	@Override
	public Object visitProcedural_if_else_stmt(PSSParser.Procedural_if_else_stmtContext ctx) {
		PSSExpression cond = (PSSExpression) visit(ctx.expression());

		PSSProcStmt true_path = (PSSProcStmt) visit(ctx.procedural_stmt(0));
		PSSProcStmt false_path = null;

		if (ctx.procedural_stmt().size() == 2) {
			false_path = (PSSProcStmt) visit(ctx.procedural_stmt(1));
		}

		return new PSSIfElseProcStmt(cond, true_path, false_path);
	}

	@Override
	public Object visitProcedural_match_stmt(PSSParser.Procedural_match_stmtContext ctx) {
                PSSExpression cond = (PSSExpression) visit(ctx.match_expression());
                int size = ctx.procedural_match_choice().size();
                ArrayList<PSSExpression> ranges = new ArrayList<PSSExpression> (size);
                ArrayList<PSSProcStmt> stmts = new ArrayList<PSSProcStmt> (size);
                PSSProcStmt stmt = null;
                for (int i = 0; i < size; i++) {
                    if (ctx.procedural_match_choice(i).open_range_list() != null) {
                        // open range list
                        ranges.add((PSSExpression) visit(ctx.procedural_match_choice(i).open_range_list()));
                        stmts.add((PSSProcStmt) visit(ctx.procedural_match_choice(i).procedural_stmt()));
                    } else {
                        // default
                        stmt = (PSSProcStmt) visit(ctx.procedural_match_choice(i).procedural_stmt());
                    }
                }
		return new PSSMatchProcStmt(cond, ranges, stmts, stmt);
	}

	@Override
	public Object visitProcedural_break_stmt(PSSParser.Procedural_break_stmtContext ctx) {
            return new PSSBreakProcStmt();
	}

	@Override
	public Object visitProcedural_continue_stmt(PSSParser.Procedural_continue_stmtContext ctx) {
            return new PSSContinueProcStmt();
	}

	@Override
	public Object visitTarget_code_exec_block(PSSParser.Target_code_exec_blockContext ctx) {
		PSSUnsupportedScan.rejectLrm(ctx);
		rejectExecInit(ctx.exec_kind(), ctx);
		rejectExecForm(ctx.exec_kind(), ctx);
		if (ctx.exec_block_tag() != null)
			PSSUnsupportedScan.rejectLrm(ctx.exec_block_tag());
		String language = ctx.language_identifier().getText();
		PSSExecKind exec_kind = PSSExecKind.valueOf(ctx.exec_kind().getText());
		// Only an action keeps target templates. In a component or a struct the scan
		// reports every other target exec kind that PSS 3.1 Section 20.1.2 allows there,
		// and the type rejects any kind it does not allow as it rejects the procedural
		// block of that kind.
		if (!(root instanceof PSSActionModel)) {
			root.addExecBlock(new PSSExecBlock(exec_kind));
			PSSMessage.Fatal("Target-template exec " + exec_kind + " is not implemented outside an action: '"
					+ ctx.getText() + "'");
		}
		String code;
		List<String> pieces;
		if (ctx.string_literal().QUOTED_STRING() != null) {
			code = quotedString(ctx.string_literal().getText());
			rejectQuotedTemplateMustache(ctx.string_literal().QUOTED_STRING().getSymbol(), code);
			pieces = List.of(code);
		} else {
			String text = ctx.string_literal().getText();
			code = text.substring(3, text.length() - 3);
			Token token = ctx.string_literal().TRIPLE_QUOTED_STRING().getSymbol();
			rejectUnterminatedComment(token);
			String braces = PSSUnsupportedScan.braceRunMustache(token);
			if (braces != null)
				PSSMessage.Error("PSS 3.1 Section 4.7.1.1", braces);
			pieces = PSSUnsupportedScan.uncommentedPieces(text);
		}
		PSSTargetCode node = new PSSTargetCode(root, exec_kind, language, code, pieces, PSSTemplateRefParser.INSTANCE);

		((PSSActionModel) root).addTargetCode(node);
		if (exec_kind == PSSExecKind.body)
			m_bodies.add(ctx);
		return node;
	}

	/**
	 * Stops at the first embedded comment of token, a triple-quoted string, that has no end
	 * (PSS 3.1 Section 4.7.1.3): its text is no comment, and as a '{#' it is no text either.
	 */
	private static void rejectUnterminatedComment(Token token) {
		String unterminated = PSSUnsupportedScan.unterminatedComment(token);
		if (unterminated != null)
			PSSMessage.Error("PSS 3.1 Section 4.7.1.3", unterminated);
	}

	/**
	 * Stops when the action id has both an activity, even an empty one, and a body exec
	 * block: an action with an activity is compound, and a compound action shall not
	 * specify a body exec block (PSS 3.1 Section 9.2.1 a)). An action whose only sub-action
	 * content is action handle fields has no activity and stays atomic. The procedural body
	 * of an action is reported unsupported where it is built, so only target templates
	 * reach this check.
	 */
	private static void checkCompoundBody(String id, List<PSSParser.Activity_declarationContext> activities,
			List<PSSParser.Target_code_exec_blockContext> bodies) {
		if (activities.isEmpty() || bodies.isEmpty())
			return;
		PSSParser.Target_code_exec_blockContext body = bodies.get(0);
		PSSMessage.Error("PSS 3.1 Section 9.2.1", PSSUnsupportedScan.located(body, "Action '" + id
			+ "' has an activity, so it is a compound action, which specifies no body exec block; an atomic"
			+ " action that the activity traverses first takes the body: 'exec body "
			+ body.language_identifier().getText() + "'"));
	}

	/**
	 * Stops when code, the value of the quoted-string target template token, holds '{{'.
	 * PSS 3.1 Section 20.5 inserts a quoted template verbatim, as only a triple-quoted
	 * string has special elements (Section 4.7.1), while Example 308 of Section 20.5.4
	 * expands a mustache in one; such a template is reported rather than copied with its
	 * braces. As in a triple-quoted string (PSSUnsupportedScan), the mustache ends at the
	 * first '}}' after the first '{{' and opens at the last '{{' before that '}}'; with no
	 * such '}}' the text starts at the last '{{' of the first run of braces. The location is
	 * that of the characters, as written, that give that '{{', and the text runs from
	 * there to the '}}' that ends the mustache or to the end of the string.
	 */
	private static void rejectQuotedTemplateMustache(Token token, String code) {
		int at = code.indexOf("{{");
		if (at < 0)
			return;
		int close = code.indexOf("}}", at + 2);
		if (close >= 0)
			at = code.lastIndexOf("{{", close - 2);
		else
			while (at + 2 < code.length() && code.charAt(at + 2) == '{')
				at++;
		String body = token.getText().substring(1, token.getText().length() - 1);
		int from = rawIndex(body, at);
		int to = close < 0 ? body.length() : rawIndex(body, close + 2);
		PSSMessage.Error("UNSUPPORTED", new PSSUnsupportedScan.Finding(token.getTokenSource().getSourceName(),
				token.getLine(), token.getCharPositionInLine() + 1 + from, null,
				PSSMessage.unsupported(PSSUnsupportedScan.QUOTED_TEMPLATE_MUSTACHE, body.substring(from, to))).toString());
	}

	@Override
	public Object visitActivity_declaration(PSSParser.Activity_declarationContext ctx) {
		PSSScope.Context outer = m_context;
		m_context = PSSScope.Context.ACTIVITY;
		m_activities.add(ctx);
		try {
			for (int i = 0; i < ctx.activity_declaration_body_stmt().size(); i++) {
				// 'L: ;' has no activity_stmt
				PSSParser.Activity_stmtContext item = ctx.activity_declaration_body_stmt(i).activity_stmt();
				if (item == null || isEmptyStmt(item))
					continue;
				PSSActivity stmt = (PSSActivity) visit(item);
				if (stmt != null) {
					((PSSActionModel) root).addActivityStmt(stmt);
				}
			}
		} finally {
			m_context = outer;
		}
		return null;
	}

	@Override
	@SuppressWarnings("unchecked")
	public Object visitActivity_action_traversal_stmt(PSSParser.Activity_action_traversal_stmtContext ctx) {
		List<PSSActionInitializer> init = ctx.action_initializer_list() == null ? null
				: (List<PSSActionInitializer>) visit(ctx.action_initializer_list());
		String handle_id = "";
		String type_id = "";
		String array_traversal = null;

		if (ctx.identifier() != null) { // a named action handle
			handle_id = ctx.identifier().getText();
			array_traversal = PSSUnsupportedScan.lrmMessage(ctx, PSSUnsupportedScan.HANDLE_ARRAY_TRAVERSAL);
		} else {
			type_id = ctx.type_identifier().getText();
		}

		PSSTraversalActivity node = new PSSTraversalActivity(handle_id, type_id, !ctx.expression().isEmpty(),
				array_traversal);
		if (ctx.type_identifier() != null)
			node.setWhere(PSSUnsupportedScan.located(ctx.type_identifier(), ""));
		node.setInitializers(init);
		if (init != null) {
			PSSParser.Action_initializer_listContext list = ctx.action_initializer_list();
			PSSModel owner = root;
			PSSLexicalScope lex = lexical();
			String type = type_id;
			String handle = handle_id;
			boolean indexed = !ctx.expression().isEmpty();
			m_initializer_checks.add(() -> {
				if (handle.isEmpty()) {
					PSSModel t = node.findDeclaration(type, lex);
					if (t instanceof PSSActionModel)
						checkInitializerTargets(list, (PSSActionModel) t, owner);
					return;
				}
				PSSModel t = owner.fieldType(handle);
				if (t instanceof PSSDataTypeModel)
					t = ((PSSDataTypeModel) t).resolve();
				if (t instanceof PSSActionModel && !indexed)
					checkInitializerTargets(list, (PSSActionModel) t, owner);
				else if (t != null && !(t instanceof PSSArrayModel))
					PSSMessage.Error("PSS 3.1 Section 11.3.1", PSSUnsupportedScan.located(ctx, "A traversal statement"
							+ " names an action handle or an action type: '" + handle + "' is a field of type '"
							+ t.getId() + "': '" + PSSUnsupportedScan.sourceText(ctx) + "'"));
			});
		}
		PSSParser.Inline_constraints_or_emptyContext inline = ctx.inline_constraints_or_empty();
		if (inline.constraint_block() != null || inline.constraint_body_item() != null) {
			ConstraintSet set;
			PSSScope.Context outer = m_context;
			m_context = PSSScope.Context.INLINE_CONSTRAINT;
			try {
				set = inline.constraint_block() != null ? constraintBlock(inline.constraint_block())
						: (ConstraintSet) visit(inline.constraint_body_item());
			} finally {
				m_context = outer;
			}

			for (PSSConstraint item : set.constraints) {
				node.addConstraint(item);
			}
			for (PSSConstraint item : set.defaults) {
				node.addDefaultConstraint(item);
			}
		}

		return node;
	}

	@Override
	public Object visitSymbol_declaration(PSSParser.Symbol_declarationContext ctx) {
		unsupported(ctx);
		return null;
	}

	public Object visitConstraint_declaration(PSSParser.Constraint_declarationContext ctx) {
		PSSUnsupportedScan.rejectLrm(ctx);
		if (ctx.generic_constraint_declaration() != null)
			return visit(ctx.generic_constraint_declaration());
		ConstraintSet set;
		PSSScope.Context outer = m_context;
		m_context = PSSScope.Context.MEMBER_CONSTRAINT;
		try {
			List<PSSParser.Constraint_body_itemContext> items = ctx.identifier() != null
				? ctx.constraint_block().constraint_body_item()
				: ctx.constraint_set().constraint_block() != null ? ctx.constraint_set().constraint_block().constraint_body_item()
				: List.of(ctx.constraint_set().constraint_body_item());
			set = new ConstraintSet();
			for (PSSParser.Constraint_body_itemContext item : items) {
				ConstraintSet item_set = (ConstraintSet) visit(item);
				Map<String, Boolean> heads = pathHeads(item);
				for (PSSConstraint c : item_set.constraints)
					c.setHeads(heads);
				set.addAll(item_set);
			}
		} finally {
			m_context = outer;
		}

		// PSS 3.1 Section 13.1.11 g) forbids default constraints under generic constraints,
		// of which a dynamic constraint is the deprecated form (13.1.1). rejectLrm stops on
		// every dynamic constraint above; the check holds once they are modelled.
		if (ctx.getChild(0).getText().equals("dynamic") && !set.defaults.isEmpty()) {
			PSSMessage.Error("PSS 3.1 Section 13.1.11",
				"default and default disable constraints may not be used under generic constraints");
		}

		for (PSSConstraint item : set.constraints) {
			root.addConstraint(item);
		}

		for (PSSConstraint item : set.defaults) {
			root.addDefaultConstraint(item);
		}
		return set;
	}

	/**
	 * The first names of the reference paths in item, a member constraint item, each with
	 * whether every path that starts with it reads its comp next: a leading 'this' is
	 * left out, and a path that starts with a type name, '::' or 'super' has no first
	 * name. PSSHandleComp takes a constraint whose only such name of a sub-action handle
	 * reads its comp to the traversal of the handle.
	 */
	private static Map<String, Boolean> pathHeads(ParserRuleContext item) {
		Map<String, Boolean> heads = new LinkedHashMap<>();
		for (ParseTree node : Trees.findAllRuleNodes(item, PSSParser.RULE_ref_path)) {
			PSSParser.Ref_pathContext path = (PSSParser.Ref_pathContext) node;
			List<PSSParser.Member_path_elemContext> elems = new ArrayList<>();
			if (path.static_ref_path() != null) {
				PSSParser.Static_ref_pathContext head = path.static_ref_path();
				if (!head.type_identifier_elem().isEmpty() || head.getChild(0).getText().equals("::"))
					continue;
				elems.add(head.member_path_elem());
			} else if (path.getChild(0).getText().equals("super")) {
				continue;
			}
			if (path.hierarchical_id() != null)
				elems.addAll(path.hierarchical_id().member_path_elem());
			if (!elems.isEmpty() && elems.get(0).path_identifier().getText().equals("this"))
				elems.remove(0);
			if (elems.isEmpty())
				continue;
			String name = elems.get(0).getText();
			boolean comp = elems.size() > 1 && elems.get(1).getText().equals("comp");
			heads.merge(name, comp, Boolean::logicalAnd);
		}
		return heads.isEmpty() ? Collections.emptyMap() : heads;
	}

	/** True while a member, in-line or default constraint is visited. */
	private boolean inConstraint() {
		return m_context == PSSScope.Context.MEMBER_CONSTRAINT || m_context == PSSScope.Context.INLINE_CONSTRAINT;
	}

	/** The constraints of a constraint set, in the order they are written. */
	private ConstraintSet constraintSet(PSSParser.Constraint_setContext ctx) {
		if (ctx.constraint_block() != null)
			return constraintBlock(ctx.constraint_block());
		return (ConstraintSet) visit(ctx.constraint_body_item());
	}

	/** The constraints of a constraint block, in the order they are written. */
	private ConstraintSet constraintBlock(PSSParser.Constraint_blockContext ctx) {
		ConstraintSet set = new ConstraintSet();
		for (PSSParser.Constraint_body_itemContext item : ctx.constraint_body_item())
			set.addAll((ConstraintSet) visit(item));
		return set;
	}

	// An annotation (PSS 3.1 Section 7.13) is disregarded: the item it precedes stands
	// for both.
	@Override
	public Object visitConstraint_body_item(PSSParser.Constraint_body_itemContext ctx) {
		if (ctx.constraint_body_item() != null) {
			visit(ctx.annotation_usage());
			return visit(ctx.constraint_body_item());
		}
		ConstraintSet set = new ConstraintSet();
		if        (ctx.expression_constraint_item() != null) {
			set.constraints.add((PSSConstraint) visit(ctx.expression_constraint_item()));
		} else if (ctx.foreach_constraint_item() != null) {
			set = (ConstraintSet) visit(ctx.foreach_constraint_item());
		} else if (ctx.forall_constraint_item() != null) {
			visit(ctx.forall_constraint_item());
		} else if (ctx.if_constraint_item() != null) {
			set = (ConstraintSet) visit(ctx.if_constraint_item());
		} else if (ctx.implication_constraint_item() != null) {
			visit(ctx.implication_constraint_item());
		} else if (ctx.unique_constraint_item() != null) {
			set.constraints.add((PSSConstraint) visit(ctx.unique_constraint_item()));
		} else if (ctx.constant_expression() != null) {
			// Syntax: 'default' hierarchical_id '==' constant_expression ';'
			PSSExpression const_exp = (PSSExpression) visit(ctx.constant_expression());
			PSSExpression id = (PSSExpression) visit(ctx.hierarchical_id());
			PSSExpression[] compared = PSSComparisonContext.compared(id, const_exp, true);
			PSSEqualExpression equal_exp = new PSSEqualExpression(compared[0], compared[1]);
			PSSExpressionConstraint item = new PSSExpressionConstraint(equal_exp);
			item.setWhere(PSSUnsupportedScan.located(ctx, ""));
			set.defaults.add(item);
			if (m_context == PSSScope.Context.MEMBER_CONSTRAINT) {
				m_default_items.put(item, ctx);
				checkDefaultConstant(ctx.constant_expression(), ctx);
			}
		} else if (ctx.hierarchical_id() != null) {
			// Syntax: 'default' 'disable' hierarchical_id ';'
			PSSDefaultDisableConstraint item = new PSSDefaultDisableConstraint((PSSExpression) visit(ctx.hierarchical_id()));
			item.setWhere(PSSUnsupportedScan.located(ctx, ""));
			set.defaults.add(item);
			if (m_context == PSSScope.Context.MEMBER_CONSTRAINT)
				m_default_items.put(item, ctx);
		} else if (ctx.dist_directive() != null) {
			visit(ctx.dist_directive());
		} else if (ctx.soft_constraint_item() != null) {
			visit(ctx.soft_constraint_item());
		}
		// an if, foreach or unique constraint is located where it starts; the constraints
		// of a body have their own locations
		String where = PSSUnsupportedScan.located(ctx, "");
		for (PSSConstraint c : set.constraints) {
			if (c.where().isEmpty())
				c.setWhere(where);
		}
		return set;
	}

	@Override
	public Object visitExpression_constraint_item(PSSParser.Expression_constraint_itemContext ctx) {
		PSSExpression exp = (PSSExpression) visit(ctx.expression());
		if (exp instanceof PSSAggregateExpression) {
			// A constraint set, as of a traversal's in-line constraint or an if, reads '{ ... };'
			// as such a literal and its ';' when the braces are no constraint block: either they
			// are empty and the ';' cannot be an empty statement there, or a constraint in them
			// lacks its ';'.
			ParserRuleContext set = ctx.getParent() == null ? null : ctx.getParent().getParent();
			boolean whole = set instanceof PSSParser.Inline_constraints_or_emptyContext
					|| set instanceof PSSParser.Constraint_setContext;
			String text = ctx.expression().getText();
			String hint = !whole ? ""
					: text.equals("{}") ? "; a ';' after the '}' of an empty constraint block is an empty statement,"
							+ " which cannot stand here (PSS 3.1 Annex B)"
					: "; in a constraint block each constraint ends with ';'";
			PSSMessage.Error("PSS 3.1 Section 13.1.5", PSSUnsupportedScan.located(ctx, "An expression constraint is a"
					+ " logical expression: '" + text + "' is an aggregate literal" + hint));
		}

		PSSExpressionConstraint item = new PSSExpressionConstraint(exp);
		item.setWhere(PSSUnsupportedScan.located(ctx, ""));
		return item;
	}

	/** Returns the foreach constraint, and the default constraints written in its body. */
	@Override
	public Object visitForeach_constraint_item(PSSParser.Foreach_constraint_itemContext ctx) {
		String iterator_id = null;
		PSSExpression exp = null;
		String index_id = null;
		if (ctx.iterator_identifier() != null)
			iterator_id = ctx.iterator_identifier().getText();
		exp = (PSSExpression) visit(ctx.expression());
		if (ctx.index_identifier() != null)
			index_id = ctx.index_identifier().getText();
		if (index_id == null)
			index_id = foreachIndex(ctx.expression());
		/* try to separate index_identifier due to grammar ambiguity */
		if (index_id == null)
			index_id = separate_index(exp);

		int depth = m_foreach_ids.size();
		// The index that the expression holds as its last subscript is no subscript of the collection.
		Function<PSSModel, PSSModel> coll = declaredType(ctx.expression(), written(),
			index_id != null && ctx.index_identifier() == null ? 1 : 0);
		if (iterator_id != null) {
			m_foreach_ids.push(iterator_id);
			m_foreach_types.push(h -> coll == null ? null : PSSExpected.iteratorType(coll.apply(h)));
		}
		if (index_id != null) {
			m_foreach_ids.push(index_id);
			m_foreach_types.push(h -> coll == null ? null : PSSExpected.indexType(coll.apply(h)));
		}
		ConstraintSet body;
		try {
			body = constraintSet(ctx.constraint_set());
		} finally {
			while (m_foreach_ids.size() > depth) {
				m_foreach_ids.pop();
				m_foreach_types.pop();
			}
		}

		ConstraintSet set = new ConstraintSet();
		set.constraints.add(new PSSForeachConstraint(iterator_id, exp, index_id, body.constraints));
		set.defaults.addAll(body.defaults);
		return set;
	}

	@Override
	public Object visitForall_constraint_item(PSSParser.Forall_constraint_itemContext ctx) {
		unsupported(ctx);
		return null;
	}

	/** Returns the if constraint, and the default constraints written in its branches. */
	@Override
	public Object visitIf_constraint_item(PSSParser.If_constraint_itemContext ctx) {
		PSSExpression exp = (PSSExpression) visit(ctx.expression());

		PSSIfConstraint constraint = new PSSIfConstraint(exp);
		ConstraintSet set = new ConstraintSet();

		ConstraintSet true_set = constraintSet(ctx.constraint_set(0));
		constraint.addTrueConstraint(true_set.constraints);
		for (PSSConstraint item : true_set.defaults)
			((PSSExpressionConstraint) item).addGuard(exp, true);
		set.defaults.addAll(true_set.defaults);

		if (ctx.constraint_set().size() > 1) {
			ConstraintSet false_set = constraintSet(ctx.constraint_set(1));
			constraint.addFalseConstraint(false_set.constraints);
			for (PSSConstraint item : false_set.defaults)
				((PSSExpressionConstraint) item).addGuard(exp, false);
			set.defaults.addAll(false_set.defaults);
		}
		for (PSSConstraint item : set.defaults) {
			PSSParser.Constraint_body_itemContext source = m_default_items.get(item);
			if (source != null)
				checkDefaultConstant(ctx.expression(), source);
		}

		set.constraints.add(constraint);

		return set;
	}

	@Override
	public Object visitImplication_constraint_item(PSSParser.Implication_constraint_itemContext ctx) {
		unsupported(ctx);
		return null;
	}

	@Override
	public Object visitUnique_constraint_item(PSSParser.Unique_constraint_itemContext ctx) {
		PSSParser.Unique_constraint_argumentContext arg = ctx.unique_constraint_argument();
		if (arg.hierarchical_id() != null)
			return uniqueElements(arg.hierarchical_id());

		PSSUniqueConstraint constraint = new PSSUniqueConstraint();

		for (int i = 0; i < arg.hierarchical_id_list().hierarchical_id().size(); i++) {
			constraint.add((PSSMemberPathElemExpression) visit(arg.hierarchical_id_list().hierarchical_id(i)));
		}

		return constraint;
	}

	/**
	 * PSS 3.1 Section 13.1.10, the form without braces: one array or list, whose last
	 * path element may end in the slice that selects the elements. Whether the operand
	 * is an array or a list is known only when the constraint is evaluated.
	 */
	private PSSUniqueConstraint uniqueElements(PSSParser.Hierarchical_idContext operand) {
		PSSMemberPathElemExpression collection = (PSSMemberPathElemExpression) visit(operand);
		List<PSSParser.Member_path_elemContext> elems = operand.member_path_elem();
		PSSParser.Slice_boundsContext slice = elems.get(elems.size() - 1).slice_bounds();
		PSSExpression from = null;
		PSSExpression to = null;
		if (slice != null) {
			// slice_bounds: expression '..' expression? | '..' expression
			boolean has_from = slice.getChild(0) instanceof PSSParser.ExpressionContext;
			int k = 0;
			if (has_from)
				from = (PSSExpression) visit(slice.expression(k++));
			if (k < slice.expression().size())
				to = (PSSExpression) visit(slice.expression(k));
		}
		return new PSSUniqueConstraint(collection, from, to, PSSUnsupportedScan.located(operand, ""),
				operand.getText());
	}

	/**
	 * True when elem ends the operand of a unique constraint without braces, where a
	 * slice selects the elements that are unique (PSS 3.1 Section 13.1.10.1).
	 */
	private static boolean isUniqueOperandEnd(PSSParser.Member_path_elemContext elem) {
		if (!(elem.getParent() instanceof PSSParser.Hierarchical_idContext))
			return false;
		PSSParser.Hierarchical_idContext id = (PSSParser.Hierarchical_idContext) elem.getParent();
		List<PSSParser.Member_path_elemContext> elems = id.member_path_elem();
		return elems.get(elems.size() - 1) == elem && id.getParent() instanceof PSSParser.Unique_constraint_argumentContext;
	}

	private ParserRuleContext getBinaryOperator(PSSParser.ExpressionContext ctx) {
		if (ctx.binary_operator_precedence3() != null)
			return ctx.binary_operator_precedence3();
		if (ctx.binary_operator_precedence4() != null)
			return ctx.binary_operator_precedence4();
		if (ctx.binary_operator_precedence5() != null)
			return ctx.binary_operator_precedence5();
		if (ctx.binary_operator_precedence6() != null)
			return ctx.binary_operator_precedence6();
		if (ctx.binary_operator_precedence7() != null)
			return ctx.binary_operator_precedence7();
		if (ctx.binary_operator_precedence8() != null)
			return ctx.binary_operator_precedence8();
		if (ctx.binary_operator_precedence9() != null)
			return ctx.binary_operator_precedence9();
		if (ctx.binary_operator_precedence10() != null)
			return ctx.binary_operator_precedence10();
		if (ctx.binary_operator_precedence11() != null)
			return ctx.binary_operator_precedence11();
		if (ctx.binary_operator_precedence12() != null)
			return ctx.binary_operator_precedence12();
		if (ctx.binary_operator_precedence13() != null)
			return ctx.binary_operator_precedence13();
		return null;
	}

	/** The relational and equality operators (PSS 3.1 Table 22). */
	private static final Set<String> COMPARISONS = Set.of("==", "!=", ">", ">=", "<", "<=");

	@Override
	public Object visitExpression(PSSParser.ExpressionContext ctx) {
		ParserRuleContext binop = getBinaryOperator(ctx);
		if (binop != null) {
			PSSExpression left = (PSSExpression) visit(ctx.expression(0));
			PSSExpression right = (PSSExpression) visit(ctx.expression(1));
			String op = binop.getText();

			if (COMPARISONS.contains(op)) {
				PSSExpression[] compared = PSSComparisonContext.compared(left, right,
						op.equals("==") || op.equals("!="));
				left = compared[0];
				right = compared[1];
			}
			switch (op) {
				case "==":
					return new PSSEqualExpression(left, right);
				case "!=":
					return new PSSNotEqualExpression(left, right);
				case ">":
					return new PSSGreaterThanExpression(left, right);
				case ">=":
					return new PSSGreaterEqualExpression(left, right);
				case "<":
					return new PSSLessThanExpression(left, right);
				case "<=":
					return new PSSLessEqualExpression(left, right);
				case "+":
					return new PSSAddExpression(left, right);
				case "-":
					return new PSSSubExpression(left, right);
				case "*":
					return new PSSMulExpression(left, right);
				case "/":
					return new PSSDivExpression(left, right, inConstraint());
				case "%":
					return new PSSModExpression(left, right, inConstraint());
				case "<<":
					return new PSSLeftShiftExpression(left, right);
				case ">>":
					return new PSSRightShiftExpression(left, right);
				case "&&":
					return new PSSLogicalAndExpression(left, right);
				case "||":
					return new PSSLogicalOrExpression(left, right);
				case "&":
					return new PSSBitwiseAndExpression(left, right);
				case "|":
					return new PSSBitwiseOrExpression(left, right);
				case "^":
					return new PSSBitwiseXorExpression(left, right);
				default:
					return new PSSBinaryExpression(left, op, right);
			}

		} else if (ctx.unary_operator() != null) {
			String op = ctx.unary_operator().getText();
			PSSExpression exp = (PSSExpression) visit(ctx.primary());

			switch (op) {
				case "!":
					return new PSSLogicalNotExpression(exp);
				case "~":
					return new PSSBitwiseNotExpression(exp);
				case "-":
					return new PSSUnaryMinusExpression(exp);
				default:
					PSSMessage.Fatal("unary operator '" + op + "'is not yet supported");
					return null;
			}
		} else if (ctx.primary() != null) {
			return visit(ctx.primary());
		} else if (ctx.open_range_list() != null) {
			PSSExpression left = (PSSExpression) visit(ctx.expression(0));
			PSSExpression right = (PSSExpression) visit(ctx.open_range_list());
			PSSExpression[] sides = PSSComparisonContext.in(left, right);
			return new PSSInExpression(sides[0], sides[1], bareIdentifier(ctx.expression(0)));
		} else if (isInCollection(ctx)) {
			PSSExpression left = (PSSExpression) visit(ctx.expression(0));
			PSSExpression right = (PSSExpression) visit(ctx.expression(1));
			PSSExpression[] sides = PSSComparisonContext.in(left, right);
			return new PSSInExpression(sides[0], sides[1], bareIdentifier(ctx.expression(0)));
		} else if (ctx.expression().size() == 3) {
			// conditional_expression, the one alternative with three operands
			PSSExpression cond = (PSSExpression) visit(ctx.expression(0));
			PSSExpression then_expr = (PSSExpression) visit(ctx.expression(1));
			PSSExpression else_expr = (PSSExpression) visit(ctx.expression(2));
			return new PSSConditionalExpression(cond, then_expr, else_expr, PSSUnsupportedScan.located(ctx, ""));
		} else {
			PSSMessage.Error("VISITOR-0001", "visitExpression is not fully implemented yet");
			return null;
		}
	}

	@Override
	public Object visitPrimary(PSSParser.PrimaryContext ctx) {

		if (ctx.string_literal() != null) {
			if (ctx.string_literal().QUOTED_STRING() != null)
				return new PSSPrimaryExpression(new PSSStringVal(quotedString(ctx.getText())));
			// The characters of a triple-quoted string are its value as written, double
			// quotes included, but for its embedded comments (PSS 3.1 Sections 4.7 and
			// 4.7.1.3). A string expression that holds another special element never gets
			// here: the scan reports it (PSSUnsupportedScan).
			rejectUnterminatedComment(ctx.string_literal().TRIPLE_QUOTED_STRING().getSymbol());
			String text = ctx.getText();
			return new PSSPrimaryExpression(new PSSStringVal(String.join("", PSSUnsupportedScan.uncommentedPieces(text))));
		} else if (ctx.number() != null) {
			if (ctx.number().floating_point_number() != null)
				return visit(ctx.number().floating_point_number());
			return new PSSPrimaryExpression(integerNumber(ctx.number()));
		} else if (ctx.bool_literal() != null) {
			String text = ctx.getText();
			return new PSSPrimaryExpression(PSSBoolVal.literal(text));
		} else if (ctx.ref_path() != null) {
			return visit(ctx.ref_path());
		} else if (ctx.paren_expr() != null) {
			return visit(ctx.paren_expr().expression());
		} else if (ctx.aggregate_literal() != null) {
			return visit(ctx.aggregate_literal());
		} else if (ctx.cast_expression() != null) {
			return visit(ctx.cast_expression());
		} else if (ctx.null_ref() != null) {
			return new PSSNullExpression(PSSUnsupportedScan.located(ctx, ""), checkNullPlace(ctx));
		} else {
			unsupported(ctx);
			return null;
		}
	}

	/** The value of number, an integer number (PSS 3.1 Section 4.6.1), or null for a floating-point number. */
	private static PSSVal integerNumber(PSSParser.NumberContext number) {
		String text = number.getText();
		if (number.BIN_NUMBER() != null)
			return PSSNumber.newBinNumber(text);
		if (number.OCT_NUMBER() != null)
			return PSSNumber.newOctNumber(text);
		if (number.DEC_NUMBER() != null)
			return PSSNumber.newDecNumber(text);
		if (number.HEX_NUMBER() != null)
			return PSSNumber.newHexNumber(text);
		BigInteger size = PSSNumber.sizeOf(text);
		if (size != null && size.compareTo(BigInteger.valueOf(PSSNumber.MAX_SIZE)) > 0)
			PSSMessage.Error("PSS 3.1 Section 4.6.1", PSSUnsupportedScan.located(number, "The size " + size
				+ " of the number '" + text + "' is larger than " + PSSNumber.MAX_SIZE + ", the largest size PSSGen takes"));
		if (number.based_bin_number() != null)
			return PSSNumber.newBasedBinNumber(text);
		if (number.based_oct_number() != null)
			return PSSNumber.newBasedOctNumber(text);
		if (number.based_dec_number() != null)
			return PSSNumber.newBasedDecNumber(text);
		if (number.based_hex_number() != null)
			return PSSNumber.newBasedHexNumber(text);
		return null;
	}

	/**
	 * PSS 3.1 Sections 7.10.1, 8.3 and 8.5.3: null is the value of a reference that refers
	 * to no entity, and an expression reads it only where a reference is compared, passed
	 * or assigned: as an operand of '==' or '!=', as the argument of a function or method
	 * call, whose parameter the call checks, or as the whole source of an assignment by
	 * '=', of an initializer or of a return value, whose target is checked when null is
	 * assigned to it. Parentheses around null are looked through. Stops on null in any
	 * other place, such as an arithmetic or logical operand, a condition or a cast.
	 *
	 * @return the source text of the assignment, initializer or return statement whose
	 *         source null is, or null for an operand or an argument
	 */
	private static String checkNullPlace(PSSParser.PrimaryContext ctx) {
		ParserRuleContext p = ctx.getParent();
		while (true) {
			if (p instanceof PSSParser.ExpressionContext && p.getChildCount() == 1
					|| p instanceof PSSParser.Paren_exprContext || p instanceof PSSParser.PrimaryContext) {
				p = p.getParent();
				continue;
			}
			if (p instanceof PSSParser.ExpressionContext
					&& ((PSSParser.ExpressionContext) p).binary_operator_precedence8() != null
					|| p instanceof PSSParser.Function_parameter_listContext)
				return null;
			break;
		}
		// The whole source of an assignment, an initializer or a return value: the type of
		// the target, a reference type or not, is known when it is assigned (PSS 3.1
		// Section 8.3), see PSSNullExpression.checkAssigned.
		if (p instanceof PSSParser.Procedural_assignment_stmtContext
				&& ((PSSParser.Procedural_assignment_stmtContext) p).assign_op().getText().equals("=")
				|| p instanceof PSSParser.Action_initializerContext
				|| p instanceof PSSParser.Procedural_return_stmtContext)
			return PSSUnsupportedScan.sourceText(p);
		// The initializer of a declaration: its type is written there.
		ParserRuleContext init = p instanceof PSSParser.Constant_expressionContext
				&& p.getParent() instanceof PSSParser.Data_instantiationContext ? p.getParent() : p;
		PSSParser.Data_typeContext declared = init instanceof PSSParser.Data_instantiationContext
				? ((PSSParser.Data_declarationContext) init.getParent()).data_type()
				: init instanceof PSSParser.Procedural_data_instantiationContext
						? ((PSSParser.Procedural_data_declarationContext) init.getParent()).data_type() : null;
		if (declared != null && declared.reference_type() != null)
			return PSSUnsupportedScan.sourceText(init);
		if (declared != null)
			p = init;
		String text = p == null ? "null" : PSSUnsupportedScan.sourceText(p);
		PSSMessage.Error("PSS 3.1 Section 7.10.1", PSSUnsupportedScan.located(ctx, PSSNullExpression.placeText(text)));
		return null;
	}

	/**
	 * True when ctx is 'expression in expression', whose right operand is the collection
	 * (PSS 3.1 Section 8.5.9).
	 */
	private static boolean isInCollection(PSSParser.ExpressionContext ctx) {
		return ctx.getChildCount() == 3 && ctx.getChild(1) instanceof TerminalNode
			&& ctx.getChild(1).getText().equals("in");
	}

	@Override
	public Object visitMember_path_elem(PSSParser.Member_path_elemContext ctx) {
		PSSUnsupportedScan.rejectLrm(ctx);
		String id = ctx.path_identifier().getText();
		List<PSSExpression> args = null;
		List<PSSExpression> indexes = new ArrayList<PSSExpression>();
		// The indexes of the left side of an action initializer are expressions of the
		// initializer, which resolve as its right side does (PSS 3.1 Section 11.3.1.1 d)).
		PSSScope.Context outer = m_context;
		if (m_context == PSSScope.Context.ACTION_INIT_TARGET)
			m_context = PSSScope.Context.ACTION_INITIALIZER;
		try {
			if (ctx.function_parameter_list() != null) {
				args = new ArrayList<PSSExpression>();
				for (int i = 0; i < ctx.function_parameter_list().expression().size(); i++) {
					args.add((PSSExpression) visit(ctx.function_parameter_list().expression(i)));
				}
			}
			// Every bracket group is a subscript (PSS 3.1 Section 8.6.2), but the last one
			// of a foreach collection that is its index identifier.
			PSSParser.ExpressionContext foreach_index = PSSUnsupportedScan.foreachIndex(ctx);
			for (PSSParser.ExpressionContext e : ctx.expression()) {
				if (e != foreach_index)
					indexes.add((PSSExpression) visit(e));
			}
		} finally {
			m_context = outer;
		}

		PSSMemberPathElemExpression elem = new PSSMemberPathElemExpression(id, args, m_context, indexes);
		elem.setAccessor(root);
		elem.setLexical(lexical());
		// Whether a slice, a method call or the built-in attribute uid is implemented
		// depends on what it applies to, which is known only when the path is evaluated;
		// its message needs the source. A slice that does not end a reference path, or
		// that is the target of an assignment, is no legal PSS 3.1 wherever it is
		// written, also in a statement that is never evaluated. Whether a name in a
		// pre_solve block is a handle-type field, which pre_solve cannot access, and
		// whether the first name of a path that names nothing else is the label of a
		// 'do' traversal, are known only then as well.
		ParserRuleContext path = pathOf(ctx);
		if (ctx.slice_bounds() != null || (args != null && PSSMemberPathElemExpression.isCollectionMethod(id))
				|| (args == null && id.equals(PSSMemberPathElemExpression.UID)) || m_in_pre_solve
				|| (args == null && path.getStart() == ctx.getStart())) {
			String where = PSSUnsupportedScan.located(path, "");
			String source = sourceUpTo(path, ctx.getStop());
			// The slice that ends the operand of unique belongs to the constraint
			// (uniqueElements), and the path names the whole array or list.
			if (ctx.slice_bounds() != null && !isUniqueOperandEnd(ctx)) {
				PSSParser.Ref_pathContext sliced = slicedRefPath(ctx);
				if (sliced == null)
					PSSMemberPathElemExpression.rejectMisplacedSlice(where, source);
				if (sliced.getParent() instanceof PSSParser.Procedural_assignment_stmtContext)
					PSSMemberPathElemExpression.rejectAssignedSlice(where, source);
				PSSMemberPathElemExpression.SliceUse use = sliceUse(sliced);
				if (takesNoSlice(sliced, ctx, use))
					PSSMemberPathElemExpression.rejectMisplacedSlice(where, source);
				elem.setSlice(use);
			}
			elem.setSource(where, source);
		}
		// A call on a member path; the last element of a function_ref_path is added by the
		// PSSFunctionCallExpression that visitFunction_ref_path builds, and gets its call
		// site there.
		if (args != null)
			elem.setCallSite(PSSUnsupportedScan.located(path, ""));
		return elem;
	}

	/** The reference path, call or hierarchical id that elem is an element of. */
	private static ParserRuleContext pathOf(PSSParser.Member_path_elemContext elem) {
		ParserRuleContext p = elem;
		while (p.getParent() instanceof PSSParser.Hierarchical_idContext
				|| p.getParent() instanceof PSSParser.Static_ref_pathContext
				|| p.getParent() instanceof PSSParser.Ref_pathContext
				|| p.getParent() instanceof PSSParser.Function_ref_pathContext
				|| p.getParent() instanceof PSSParser.Function_callContext)
			p = p.getParent();
		return p;
	}

	/** The text of the tokens of path up to stop, without white space, as getText() gives it. */
	private static String sourceUpTo(ParseTree path, Token stop) {
		StringBuilder sb = new StringBuilder();
		appendUpTo(path, stop.getTokenIndex(), sb);
		return sb.toString();
	}

	private static void appendUpTo(ParseTree t, int stop, StringBuilder sb) {
		if (t instanceof TerminalNode) {
			Token token = ((TerminalNode) t).getSymbol();
			if (token.getTokenIndex() <= stop && token.getType() != Token.EOF)
				sb.append(token.getText());
			return;
		}
		for (int i = 0; i < t.getChildCount(); i++)
			appendUpTo(t.getChild(i), stop, sb);
	}

	/**
	 * The reference path that elem, which carries a slice, ends, or null. PSS 3.1 B.18
	 * has a slice only at the end of a ref_path, with no bit slice after it; the
	 * hierarchical ids of other statements (a bind, 'unique { ... }', a default
	 * constraint, ...), the elements before a '.' and those of a function call take
	 * none (B.19).
	 */
	private static PSSParser.Ref_pathContext slicedRefPath(PSSParser.Member_path_elemContext elem) {
		ParserRuleContext p = elem.getParent();
		if (p instanceof PSSParser.Hierarchical_idContext) {
			List<PSSParser.Member_path_elemContext> elems = ((PSSParser.Hierarchical_idContext) p).member_path_elem();
			if (elems.get(elems.size() - 1) != elem)
				return null;
			p = p.getParent();
		} else if (p instanceof PSSParser.Static_ref_pathContext) {
			p = p.getParent();
			if (p instanceof PSSParser.Ref_pathContext && ((PSSParser.Ref_pathContext) p).hierarchical_id() != null)
				return null;
		}
		if (!(p instanceof PSSParser.Ref_pathContext) || ((PSSParser.Ref_pathContext) p).bit_slice() != null)
			return null;
		return (PSSParser.Ref_pathContext) p;
	}

	/**
	 * Stops on a slice in a path under ctx, whose paths are read as text and are
	 * hierarchical ids, which take no slice (PSS 3.1 B.19).
	 */
	private static void rejectSlices(ParserRuleContext ctx) {
		for (ParseTree t : Trees.findAllRuleNodes(ctx, PSSParser.RULE_member_path_elem)) {
			PSSParser.Member_path_elemContext elem = (PSSParser.Member_path_elemContext) t;
			if (elem.slice_bounds() != null) {
				ParserRuleContext path = pathOf(elem);
				PSSMemberPathElemExpression.rejectMisplacedSlice(PSSUnsupportedScan.located(path, ""),
						sourceUpTo(path, elem.getStop()));
			}
		}
	}

	/**
	 * Where path, which ends in a slice, is used: PSS 3.1 has array slices only on the
	 * collection of 'in' (Section 8.5.9) and on the operand of 'unique' without braces
	 * (Section 13.1.10.1), which is a hierarchical id and never reaches here.
	 */
	private static PSSMemberPathElemExpression.SliceUse sliceUse(PSSParser.Ref_pathContext path) {
		if (!(path.getParent() instanceof PSSParser.PrimaryContext))
			return PSSMemberPathElemExpression.SliceUse.OTHER;
		ParserRuleContext e = path.getParent().getParent();
		if (!(e instanceof PSSParser.ExpressionContext) || ((PSSParser.ExpressionContext) e).unary_operator() != null)
			return PSSMemberPathElemExpression.SliceUse.OTHER;
		if (e.getParent() instanceof PSSParser.ExpressionContext && e.getParent().getChild(2) == e
				&& isInCollection((PSSParser.ExpressionContext) e.getParent()))
			return PSSMemberPathElemExpression.SliceUse.IN_COLLECTION;
		return PSSMemberPathElemExpression.SliceUse.OTHER;
	}

	/** What the declaration of a name says about a slice of the name. */
	private enum Sliceable {
		/** a string, whose slice is a sub-string (PSS 3.1 Section 8.6.3) */
		STRING,
		/** an array or a list, sliced only as the collection of 'in' or the operand of 'unique' */
		COLLECTION,
		/** an integer, a bool, a map or a set, which no slice applies to */
		NEVER,
		/** a type that the declaration does not show, or no declaration found */
		UNKNOWN
	}

	/**
	 * True when path, which ends in the slice of elem, is one name whose declaration
	 * around the path gives it a type that takes no slice there (PSS 3.1 Section 8.6.3).
	 * Such a slice is no legal PSS 3.1 whether or not it is ever evaluated, so it is
	 * reported where it is written. Any other slice is judged when it is evaluated, with
	 * the instance the path names (PSSMemberPathElemExpression.rejectSlice).
	 */
	private static boolean takesNoSlice(PSSParser.Ref_pathContext path, PSSParser.Member_path_elemContext elem,
			PSSMemberPathElemExpression.SliceUse use) {
		// one name is a static_ref_path of one element, or after 'super.' a hierarchical_id
		if (path.static_ref_path() == null || path.hierarchical_id() != null
				|| path.static_ref_path().getChildCount() != 1 || elem.function_parameter_list() != null
				|| !elem.expression().isEmpty() || elem.path_identifier().identifier() == null)
			return false;
		Sliceable kind = declaredSliceable(path, elem.path_identifier().getText());
		return kind == Sliceable.NEVER
			|| kind == Sliceable.COLLECTION && use == PSSMemberPathElemExpression.SliceUse.OTHER;
	}

	/**
	 * What the declaration that the name at path resolves to says about a slice. Only
	 * the declarations that are certain to be the one are read: a local variable declared
	 * before path in a block around it, a parameter of the function around it, and a
	 * field that the action, struct or component around it declares itself. A name that
	 * an iterator or index of a statement around path may be, a name in an activity
	 * (whose in-line constraints resolve in the traversed action), and a name with no
	 * such declaration or with more than one are UNKNOWN.
	 */
	private static Sliceable declaredSliceable(PSSParser.Ref_pathContext path, String name) {
		int at = path.getStart().getTokenIndex();
		for (ParserRuleContext a = path.getParent(); a != null; a = a.getParent()) {
			for (ParserRuleContext it : a.getRuleContexts(PSSParser.Iterator_identifierContext.class)) {
				if (it.getText().equals(name))
					return Sliceable.UNKNOWN;
			}
			for (ParserRuleContext ix : a.getRuleContexts(PSSParser.Index_identifierContext.class)) {
				if (ix.getText().equals(name))
					return Sliceable.UNKNOWN;
			}
			List<PSSParser.Procedural_stmtContext> block = null;
			if (a instanceof PSSParser.Procedural_sequence_block_stmtContext)
				block = ((PSSParser.Procedural_sequence_block_stmtContext) a).procedural_stmt();
			else if (a instanceof PSSParser.Exec_blockContext)
				block = ((PSSParser.Exec_blockContext) a).procedural_stmt();
			else if (a instanceof PSSParser.Procedural_functionContext)
				block = ((PSSParser.Procedural_functionContext) a).procedural_stmt();
			if (block != null) {
				Sliceable local = localSliceable(block, name, at);
				if (local != null)
					return local;
			}
			if (a instanceof PSSParser.Procedural_functionContext) {
				for (PSSParser.Function_parameterContext p : ((PSSParser.Procedural_functionContext) a)
						.function_prototype().function_parameter_list_prototype().function_parameter()) {
					if (p.identifier() != null && p.identifier().getText().equals(name))
						return p.data_type() == null ? Sliceable.UNKNOWN : sliceable(p.data_type(), false);
				}
				return Sliceable.UNKNOWN;
			}
			if (a instanceof PSSParser.Action_declarationContext || a instanceof PSSParser.Struct_declarationContext
					|| a instanceof PSSParser.Component_declarationContext)
				return fieldSliceable(a, name);
			if (isNameScope(a))
				return Sliceable.UNKNOWN;
		}
		return Sliceable.UNKNOWN;
	}

	/** A construct other than an action, struct or component whose body resolves names in a scope of its own. */
	private static boolean isNameScope(ParserRuleContext c) {
		return c instanceof PSSParser.Activity_declarationContext || c instanceof PSSParser.Extend_stmtContext
			|| c instanceof PSSParser.Override_action_declarationContext
			|| c instanceof PSSParser.Covergroup_declarationContext
			|| c instanceof PSSParser.Covergroup_instantiationContext
			|| c instanceof PSSParser.Symbol_declarationContext || c instanceof PSSParser.Monitor_declarationContext
			|| c instanceof PSSParser.Package_declarationContext;
	}

	/** The local variable name that block declares before the token at, or null. */
	private static Sliceable localSliceable(List<PSSParser.Procedural_stmtContext> block, String name, int at) {
		Sliceable found = null;
		for (PSSParser.Procedural_stmtContext stmt : block) {
			PSSParser.Procedural_data_declarationContext decl = stmt.procedural_data_declaration();
			if (decl == null || decl.getStart().getTokenIndex() > at)
				continue;
			for (PSSParser.Procedural_data_instantiationContext inst : decl.procedural_data_instantiation()) {
				if (inst.identifier().getText().equals(name))
					found = found == null ? sliceable(decl.data_type(), !inst.array_dim().isEmpty()) : Sliceable.UNKNOWN;
			}
		}
		return found;
	}

	/** The field name that type, an action, struct or component declaration, declares itself. */
	private static Sliceable fieldSliceable(ParserRuleContext type, String name) {
		Sliceable found = null;
		for (ParseTree t : Trees.findAllRuleNodes(type, PSSParser.RULE_data_declaration)) {
			PSSParser.Data_declarationContext decl = (PSSParser.Data_declarationContext) t;
			ParserRuleContext owner = decl.getParent();
			while (owner != type && !(owner instanceof PSSParser.Action_declarationContext)
					&& !(owner instanceof PSSParser.Struct_declarationContext)
					&& !(owner instanceof PSSParser.Component_declarationContext) && !isNameScope(owner))
				owner = owner.getParent();
			if (owner != type)
				continue;
			for (PSSParser.Data_instantiationContext inst : decl.data_instantiation()) {
				if (inst.identifier().getText().equals(name))
					found = found == null ? sliceable(decl.data_type(), !inst.array_dim().isEmpty()) : Sliceable.UNKNOWN;
			}
		}
		return found == null ? Sliceable.UNKNOWN : found;
	}

	/** What a declaration with the type and, when dims, an array dimension says about a slice. */
	private static Sliceable sliceable(PSSParser.Data_typeContext type, boolean dims) {
		if (dims)
			return Sliceable.COLLECTION;
		if (type.collection_type() != null) {
			PSSParser.Collection_typeContext c = type.collection_type();
			return c.array_type() != null || c.list_type() != null ? Sliceable.COLLECTION : Sliceable.NEVER;
		}
		if (type.scalar_data_type() != null) {
			PSSParser.Scalar_data_typeContext s = type.scalar_data_type();
			if (s.string_type() != null)
				return Sliceable.STRING;
			if (s.integer_type() != null || s.bool_type() != null)
				return Sliceable.NEVER;
		}
		return Sliceable.UNKNOWN;
	}

	@Override
	public Object visitHierarchical_id(PSSParser.Hierarchical_idContext ctx) {
		PSSMemberPathElemExpression r = null;
		PSSMemberPathElemExpression p = null;
		for (int i = 0; i < ctx.member_path_elem().size(); i++) {
			PSSMemberPathElemExpression e = (PSSMemberPathElemExpression) visit(ctx.member_path_elem(i));
			if (r == null)
				r = e;
			e.setParent(p);
			p = e;
		}

		return r;
	}

	@Override
	public Object visitRef_path(PSSParser.Ref_pathContext ctx) {
		if (ctx.static_ref_path() == null)
			PSSMessage.Fatal("super in ref_path is not implemented");

		String type_identifier_elem = null;
		rejectTemplateInstances(ctx.static_ref_path().type_identifier_elem());
		if (ctx.static_ref_path().type_identifier_elem() != null) {
			List<String> strs = new ArrayList<String>();
			for (int i = 0; i < ctx.static_ref_path().type_identifier_elem().size(); i++) {
				strs.add(ctx.static_ref_path().type_identifier_elem(i).getText() + "::");
			}
			type_identifier_elem = String.join("", strs);
			// A leading '::' starts the qualifier at the outermost namespace (PSS 3.1 Section 18.3).
			if (ctx.static_ref_path().getChild(0).getText().equals("::"))
				type_identifier_elem = "::" + type_identifier_elem;
		}

		PSSMemberPathElemExpression static_ref_path = (PSSMemberPathElemExpression) visit(ctx.static_ref_path().member_path_elem());
		if (type_identifier_elem != null)
			static_ref_path.setQualifiedWhere(PSSUnsupportedScan.located(ctx, ""));

		if (ctx.hierarchical_id() != null) {
			PSSMemberPathElemExpression hierarchical_id = (PSSMemberPathElemExpression) visit(ctx.hierarchical_id());
			hierarchical_id.setParent(static_ref_path);
		}

		PSSExpression bit_slice_from = null;
		PSSExpression bit_slice_to = null;
		if (ctx.bit_slice() != null) {
			bit_slice_to = (PSSExpression) visit(ctx.bit_slice().constant_expression(0));
			bit_slice_from = (PSSExpression) visit(ctx.bit_slice().constant_expression(1));
		}

		return new PSSRefPathExpression(type_identifier_elem, static_ref_path, bit_slice_from, bit_slice_to);
	}

	@Override
	public Object visitAggregate_literal(PSSParser.Aggregate_literalContext ctx) {
		if (ctx.empty_aggregate_literal() != null) {
			return new PSSAggregateExpression();
		} else if (ctx.value_list_literal() != null) {
			PSSAggregateExpression exp = new PSSAggregateExpression();
			for (int i = 0; i < ctx.value_list_literal().expression().size(); i++) {
				PSSExpression item = (PSSExpression) visit(ctx.value_list_literal().expression(i));
				exp.addExpression(item);
			}
			return exp;
		} else if (ctx.map_literal() != null) {
			PSSMapExpression exp = new PSSMapExpression();
			for (int i = 0; i < ctx.map_literal().map_literal_item().size(); i++) {
				PSSExpression key = (PSSExpression) visit(ctx.map_literal().map_literal_item(i).expression(0));
				PSSExpression val = (PSSExpression) visit(ctx.map_literal().map_literal_item(i).expression(1));
				exp.add(key, val);
			}
			return exp;
		} else {
			unsupported(ctx);
			return null;
		}
	}

	@Override
	public Object visitCast_expression(PSSParser.Cast_expressionContext ctx) {
		PSSUnsupportedScan.rejectLrm(ctx);
		// A float cast is reported here and not by the scan: a source written for PSS 2.0
		// may hold one, read as a cast to a type named float32, where it is never visited.
		if (ctx.casting_type().float_type() != null)
			PSSMessage.Error("UNSUPPORTED", PSSUnsupportedScan.lrmMessage(ctx, PSSUnsupportedScan.FLOAT_CAST));
		PSSModel cast_type = ((TypeSpec) visit(ctx.casting_type())).model;
		PSSExpression rhs_exp = (PSSExpression) visit(ctx.primary());
		return new PSSCastExpression(cast_type, rhs_exp, PSSUnsupportedScan.located(ctx, ""), ctx.getText());
	}

	@Override
	public Object visitCasting_type(PSSParser.Casting_typeContext ctx) {
		if (ctx.integer_type() != null) {
			return visit(ctx.integer_type());
		} else if (ctx.bool_type() != null) {
			PSSMessage.Fatal("Cast to bool_type is not yet supported: '" + ctx.getText() + "'");
		} else if (ctx.enum_type() != null) {
			PSSMessage.Fatal("Cast to enum_type is not yet supported: '" + ctx.getText() + "'");
		} else if (ctx.type_identifier() != null) {
			PSSMessage.Fatal("Cast to user-defined type is not yet supported: '" + ctx.getText() + "'");
		} else {
			unsupported(ctx);
		}
		return null;
	}

	@Override
	public Object visitOpen_range_list(PSSParser.Open_range_listContext ctx) {
		PSSOpenRangeListExpression open_range_list = new PSSOpenRangeListExpression();
		for (int i = 0; i < ctx.open_range_value().size(); i++) {
			PSSOpenRangeValueExpression value = (PSSOpenRangeValueExpression) visit(ctx.open_range_value(i));
			open_range_list.addOpenRangeValueExpression(value);
		}
		return open_range_list;
	}

	@Override
	public Object visitOpen_range_value(PSSParser.Open_range_valueContext ctx) {
		if (ctx.expression().size() == 2 && ctx.RANGE() != null) {	// expression '..' expression
			PSSExpression begin = (PSSExpression) visit(ctx.expression(0));
			PSSExpression end = (PSSExpression) visit(ctx.expression(1));
			return new PSSOpenRangeValueExpression(begin, end);
		} else if (ctx.expression().size() == 1 && ctx.RANGE() == null) {	// expression
			PSSExpression begin = (PSSExpression) visit(ctx.expression(0));
			return new PSSOpenRangeValueExpression(begin);
		} else {
			unsupported(ctx);
			return null;
		}
	}

	@Override
	public Object visitFunction_call(PSSParser.Function_callContext ctx) {
		rejectTemplateInstances(ctx.type_identifier_elem());
		PSSFunctionCallExpression call = (PSSFunctionCallExpression) visit(ctx.function_ref_path());
		List<String> pkg = new ArrayList<String>();
		for (PSSParser.Type_identifier_elemContext elem : ctx.type_identifier_elem())
			pkg.add(elem.getText());
		// A leading '::' starts the qualifier at the outermost namespace (PSS 3.1 Section 18.3).
		String root_prefix = ctx.getChild(0).getText().equals("::") ? "::" : "";
		if (!pkg.isEmpty() || !root_prefix.isEmpty())
			call.setPackage(root_prefix + String.join("::", pkg));
		return call;
	}

	@Override
	public Object visitFunction_ref_path(PSSParser.Function_ref_pathContext ctx) {
		PSSMemberPathElemExpression path = null;
		PSSMemberPathElemExpression parent = null;
		for (int i = 0; i < ctx.member_path_elem().size(); i++) {
			PSSMemberPathElemExpression e = (PSSMemberPathElemExpression) visit(ctx.member_path_elem(i));
			if (path == null)
				path = e;
			e.setParent(parent);
			parent = e;
		}

		String id = ctx.identifier().getText();

		List<PSSExpression> args = new ArrayList<PSSExpression>();
		List<PSSParser.ExpressionContext> args_ctx = ctx.function_parameter_list().expression();
		for (int i = 0; i < args_ctx.size(); i++) {
			args.add((PSSExpression) visitExpression(args_ctx.get(i)));
		}

		PSSFunctionCallExpression call = new PSSFunctionCallExpression(path, id, args, m_context);
		call.setLexical(lexical());
		call.setAccessor(root);
		ParserRuleContext where = ctx.getParent() instanceof PSSParser.Function_callContext
				? (ParserRuleContext) ctx.getParent() : ctx;
		if (PSSMemberPathElemExpression.isCollectionMethod(id))
			call.setSource(PSSUnsupportedScan.located(where, ""), where.getText());
		call.setCallSite(PSSUnsupportedScan.located(where, ""));
		return call;
	}

	@Override
	public Object visitActivity_bind_stmt(PSSParser.Activity_bind_stmtContext ctx) {
		rejectSlices(ctx);
		String id = ctx.hierarchical_id().getText();

		PSSBindActivity node = new PSSBindActivity(id);
		node.setSource(PSSUnsupportedScan.located(ctx, ""), ctx.getText());

		// PSS 3.1 Section 11.9: each item of a list is an operand of its own, as a single
		// item is
		PSSParser.Activity_bind_item_or_listContext items = ctx.activity_bind_item_or_list();
		if (items.hierarchical_id_list() != null) {
			for (PSSParser.Hierarchical_idContext item : items.hierarchical_id_list().hierarchical_id())
				node.addBindItem(item.getText());
		} else {
			node.addBindItem(items.hierarchical_id().getText());
		}

		return node;
	}

	@Override
	public Object visitActivity_if_else_stmt(PSSParser.Activity_if_else_stmtContext ctx) {
		PSSExpression cond = (PSSExpression) visit(ctx.expression());

		PSSIfElseActivity if_else_stmt = new PSSIfElseActivity(cond);

		PSSActivity true_stmt = (PSSActivity) visit(ctx.activity_stmt(0));
		if_else_stmt.addTrueStmt(true_stmt);

		if (ctx.activity_stmt().size() == 2) {
			PSSActivity false_stmt = (PSSActivity) visit(ctx.activity_stmt(1));
			if_else_stmt.addFalseStmt(false_stmt);
		}

		return if_else_stmt;
	}

	@Override
	public Object visitActivity_repeat_stmt(PSSParser.Activity_repeat_stmtContext ctx) {
		String index_id = "";

		if (ctx.index_identifier() != null) {
			index_id = ctx.index_identifier().getText();
		}

		PSSExpression count = (PSSExpression) visit(ctx.expression());

		PSSActivity stmt = (PSSActivity) visit(ctx.activity_stmt());

		// 'repeat activity_stmt while ( expression ) ;' has its body before the expression
		if (ctx.getChild(1) == ctx.activity_stmt())
			return new PSSRepeatWhileActivity(count, stmt);
		return new PSSRepeatActivity(count, stmt, index_id, PSSUnsupportedScan.located(ctx.expression(), ""));
	}

	@Override
	public Object visitActivity_sequence_block_stmt(PSSParser.Activity_sequence_block_stmtContext ctx) {
		PSSSequenceActivity sequence_stmt = new PSSSequenceActivity();
		for (int i = 0; i < ctx.activity_stmt().size(); i++) {
			if (isEmptyStmt(ctx.activity_stmt(i)))
				continue;
			PSSActivity stmt = (PSSActivity) visit(ctx.activity_stmt(i));
			sequence_stmt.addActivity(stmt);

		}
		return sequence_stmt;
	}

	@Override
	public Object visitActivity_parallel_stmt(PSSParser.Activity_parallel_stmtContext ctx) {
		unsupported(ctx);
		return null;
	}

	@Override
	public Object visitActivity_schedule_stmt(PSSParser.Activity_schedule_stmtContext ctx) {
		PSSScheduleActivity schedule_stmt = new PSSScheduleActivity(PSSUnsupportedScan.located(ctx, ""));
		for (int i = 0; i < ctx.activity_stmt().size(); i++) {
			if (isEmptyStmt(ctx.activity_stmt(i)))
				continue;
			PSSActivity stmt = (PSSActivity) visit(ctx.activity_stmt(i));
			schedule_stmt.addActivity(stmt);
		}
		return schedule_stmt;
	}

	@Override
	public Object visitActivity_foreach_stmt(PSSParser.Activity_foreach_stmtContext ctx) {
		String iterator_id = null;
		PSSExpression exp = null;
		PSSActivity stmt = null;
		String index_id = null;
		if (ctx.iterator_identifier() != null)
			iterator_id = ctx.iterator_identifier().getText();
		exp = (PSSExpression) visit(ctx.expression());
		if (ctx.index_identifier() != null)
			index_id = ctx.index_identifier().getText();
		stmt = (PSSActivity) visit(ctx.activity_stmt());

		if (index_id == null)
			index_id = foreachIndex(ctx.expression());
		/* try to separate index_identifier due to grammar ambiguity */
		if (index_id == null)
			index_id = separate_index(exp);

		return new PSSForeachActivity(iterator_id, exp, index_id, stmt);
	};

	@Override
	public Object visitActivity_select_stmt(PSSParser.Activity_select_stmtContext ctx) {
		PSSSelectActivity select_stmt = new PSSSelectActivity(PSSUnsupportedScan.located(ctx, ""));

		int branches = 0;
		for (int i = 0; i < ctx.select_branch().size(); i++) {
			if (isRedundantBranch(ctx.select_branch(i)))
				continue;
			PSSSelectBranchActivity select_branch = (PSSSelectBranchActivity) visit(ctx.select_branch(i));
			select_stmt.addBranch(select_branch);
			branches++;
		}

		// PSS 3.1 Section 11.4.4: a select has at least two branches.
		if (branches < 2) {
			PSSMessage.Error("PSS 3.1 Section 11.4.4", "the select at line " + ctx.getStart().getLine() + " has " + branches
					+ " branch" + (branches == 1 ? "" : "es") + " once its redundant ';' are ignored; a select shall have at least two branches");
		}

		return select_stmt;
	}

	// A bare ';' between the branches of a select is a redundant semicolon; with a guard
	// or a weight it is written as a branch on purpose and stays an empty branch.
	private static boolean isRedundantBranch(PSSParser.Select_branchContext ctx) {
		return ctx.select_branch_cond() == null && ctx.select_branch_weight() == null
				&& isEmptyStmt(ctx.activity_stmt());
	}

	@Override
	public Object visitSelect_branch(PSSParser.Select_branchContext ctx) {
		PSSExpression cond = null;
		PSSExpression weight = null;

		if (ctx.select_branch_cond() != null) {
			cond = (PSSExpression) visit(ctx.select_branch_cond().expression());
		}

		if (ctx.select_branch_weight() != null) {
			weight = (PSSExpression) visit(ctx.select_branch_weight().expression());
		}

		PSSActivity stmt = (PSSActivity) visit(ctx.activity_stmt());

		return new PSSSelectBranchActivity(stmt, cond, weight);
	}

	@Override
	public Object visitActivity_match_stmt(PSSParser.Activity_match_stmtContext ctx) {
                PSSExpression cond = (PSSExpression) visit(ctx.match_expression());
                PSSMatchActivity match_stmt = new PSSMatchActivity(cond);

                for (PSSParser.Match_choiceContext choice_ctx : ctx.match_choice()) {
                        if (choice_ctx.open_range_list() != null) {
                            // open range list
                            PSSExpression r = (PSSExpression) visit(choice_ctx.open_range_list());
                            PSSActivity s = (PSSActivity) visit(choice_ctx.activity_stmt());
                            match_stmt.addChoice(r, s);
                        } else {
                            // default
                            PSSActivity s = (PSSActivity) visit(choice_ctx.activity_stmt());
                            match_stmt.addDefaultChoice(s);
                        }
                }
		return match_stmt;
	}

	// Every activity statement builds exactly one activity node: the empty statement
	// ';' (PSS 3.1 B.9) builds an empty sequence, so that it can be the body of an if,
	// a repeat, a foreach, a guarded or weighted select branch or a match choice; the
	// other alternatives that would build none are rejected here. An annotation (PSS 3.1
	// Section 7.13) is disregarded: the statement it precedes stands for both.
	@Override
	public Object visitActivity_stmt(PSSParser.Activity_stmtContext ctx) {
		if (ctx.activity_stmt() != null) {
			visit(ctx.annotation_usage());
			return visit(ctx.activity_stmt());
		}
		if (isEmptyStmt(ctx)) {
			return new PSSSequenceActivity();
		}
		if (ctx.labeled_activity_stmt() == null && ctx.activity_bind_stmt() == null
				&& ctx.activity_super_stmt() == null) {
			unsupported(ctx);
		}
		// PSS 3.1 Section 11.3.1.1: only the traversal of an action type takes a label,
		// which then names its action handle (c)).
		if (ctx.label_identifier() != null && ctx.labeled_activity_stmt().activity_action_traversal_stmt() != null
				&& ctx.labeled_activity_stmt().activity_action_traversal_stmt().identifier() != null)
			PSSMessage.Error("PSS 3.1 Section 11.3.1.1", PSSUnsupportedScan.located(ctx,
				"a traversal of an action handle shall not be labeled; a label names the action of a 'do' traversal: '"
					+ ctx.getText() + "'"));
		return visitChildren(ctx);
	}

	/**
	 * PSS 3.1 Section 11.8.2: a label is unique in its named sub-activity, the nearest
	 * labeled statement around it, and differs from the names of the local variables
	 * there, named action handles included. Labels at the top level of the activities,
	 * 'L: ;' among them, share the scope of the action, so a label there differs from
	 * the action handles that are fields of the action: 'L.x' from the action's scope
	 * would name both (Example 123). A data field is no action handle and may share a
	 * label's name. The type of a field may be declared later, so checkLabelNames checks
	 * these labels once every declaration is known. The label of a 'do' traversal names
	 * an action handle (11.3.1.1 c)), the label of another statement a sub-activity that
	 * a path goes through (11.8.3); the action records these labels, so that a path that
	 * starts at one is reported as unsupported where name resolution finds nothing else.
	 */
	private void checkActivityLabels(PSSActionModel action, List<PSSParser.Activity_declarationContext> activities) {
		Map<String, ParserRuleContext> top = new LinkedHashMap<String, ParserRuleContext>();
		Map<String, Boolean> labels = new HashMap<String, Boolean>();
		for (PSSParser.Activity_declarationContext activity : activities)
			collectLabels(activity, top, labels);
		if (!labels.isEmpty())
			action.setActivityLabels(labels);
		for (Map.Entry<String, ParserRuleContext> e : top.entrySet()) {
			String label = e.getKey();
			ParserRuleContext stmt = e.getValue();
			if (action.declaresField(label))
				m_label_checks.add(() -> {
					if (action.declaresActionHandle(label))
						PSSMessage.Error("PSS 3.1 Section 11.8.2", PSSUnsupportedScan.located(stmt, "the label '" + label
							+ "' is the name of an action handle of action '" + action.getId() + "': '" + stmt.getText() + "'"));
				});
		}
	}

	/**
	 * Checks the labels under t and adds them to scope, the labels of its named
	 * sub-activity, and to labels, mapped to true for a 'do' traversal and to false for
	 * a named sub-activity; a label used for both is the label of a 'do' traversal.
	 */
	private static void collectLabels(ParseTree t, Map<String, ParserRuleContext> scope, Map<String, Boolean> labels) {
		PSSParser.Label_identifierContext label_ctx = null;
		if (t instanceof PSSParser.Activity_stmtContext)
			label_ctx = ((PSSParser.Activity_stmtContext) t).label_identifier();
		else if (t instanceof PSSParser.Activity_declaration_body_stmtContext)
			label_ctx = ((PSSParser.Activity_declaration_body_stmtContext) t).label_identifier();
		if (label_ctx != null) {
			ParserRuleContext stmt = (ParserRuleContext) t;
			String label = label_ctx.getText();
			if (scope.containsKey(label))
				PSSMessage.Error("PSS 3.1 Section 11.8.2", PSSUnsupportedScan.located(stmt, "the label '" + label
					+ "' is used twice in one named sub-activity: '" + stmt.getText() + "'"));
			scope.put(label, stmt);
			// 'L: ;' labels nothing
			if (!(t instanceof PSSParser.Activity_stmtContext))
				return;
			PSSParser.Labeled_activity_stmtContext labeled = ((PSSParser.Activity_stmtContext) t).labeled_activity_stmt();
			if (labeled.activity_action_traversal_stmt() != null) {
				labels.put(label, true);
				return;
			}
			labels.merge(label, false, Boolean::logicalOr);
			collectLabels(labeled, new HashMap<String, ParserRuleContext>(), labels);
			return;
		}
		for (int i = 0; i < t.getChildCount(); i++)
			collectLabels(t.getChild(i), scope, labels);
	}

	// A block leaves its empty statements out instead of adding their node: the number
	// of elements of a schedule decides how many random numbers its order draws, and a
	// ';' shall not change the scenario of a seed. A standalone annotation '@a;' is an
	// empty statement too.
	private static boolean isEmptyStmt(PSSParser.Activity_stmtContext ctx) {
		while (ctx.activity_stmt() != null)
			ctx = ctx.activity_stmt();
		return ctx.stmt_terminator() != null;
	}

	@Override
	public Object visitSymbol_call(PSSParser.Symbol_callContext ctx) {
		unsupported(ctx);
		return null;
	}

	@Override
	public Object visitActivity_replicate_stmt(PSSParser.Activity_replicate_stmtContext ctx) {
		unsupported(ctx);
		return null;
	}

	@Override
	public Object visitActivity_super_stmt(PSSParser.Activity_super_stmtContext ctx) {
		unsupported(ctx);
		return null;
	}

	// The PSS 3.1 constructs that PSSUnsupportedScan reports wherever they appear.
	// The scan walks every source tree before it is visited, so these stubs report
	// such a construct in a tree parsed elsewhere, as a floating-point constant in a
	// template reference, and keep the visitor from modelling any of them.
	@Override
	public Object visitFloating_point_number(PSSParser.Floating_point_numberContext ctx) {
		PSSUnsupportedScan.rejectLrm(ctx);
		return null;
	}

	@Override
	public Object visitActivity_atomic_block_stmt(PSSParser.Activity_atomic_block_stmtContext ctx) {
		PSSUnsupportedScan.rejectLrm(ctx);
		return null;
	}

	@Override
	public Object visitDist_directive(PSSParser.Dist_directiveContext ctx) {
		PSSUnsupportedScan.rejectLrm(ctx);
		return null;
	}

	@Override
	public Object visitGeneric_constraint_declaration(PSSParser.Generic_constraint_declarationContext ctx) {
		PSSUnsupportedScan.rejectLrm(ctx);
		return null;
	}

	@Override
	public Object visitSoft_constraint_item(PSSParser.Soft_constraint_itemContext ctx) {
		PSSUnsupportedScan.rejectLrm(ctx);
		return null;
	}

	@Override
	public Object visitOverride_action_declaration(PSSParser.Override_action_declarationContext ctx) {
		PSSUnsupportedScan.rejectLrm(ctx);
		return null;
	}

	@Override
	public Object visitExport_function(PSSParser.Export_functionContext ctx) {
		PSSUnsupportedScan.rejectLrm(ctx);
		return null;
	}

	@Override
	public Object visitTarget_file_exec_block(PSSParser.Target_file_exec_blockContext ctx) {
		PSSUnsupportedScan.rejectLrm(ctx);
		return null;
	}

	@Override
	public Object visitTarget_template_function(PSSParser.Target_template_functionContext ctx) {
		PSSUnsupportedScan.rejectLrm(ctx);
		return null;
	}

	/**
	 * Compiles an action initializer list, in written order, the order in which it is
	 * applied (PSS 3.1 Section 11.3.1.2 a) leaves it unspecified). The left side of each
	 * initializer resolves in the traversed action, its right side and the indexes of its
	 * left side as an in-line constraint does (Sections 11.3.1.1 d), 13.1.4).
	 *
	 * @return the list of PSSActionInitializer
	 */
	@Override
	public Object visitAction_initializer_list(PSSParser.Action_initializer_listContext ctx) {
		List<PSSActionInitializer> list = new ArrayList<PSSActionInitializer>();
		for (PSSParser.Action_initializerContext a : ctx.action_initializer()) {
			String text = PSSUnsupportedScan.sourceText(a);
			for (PSSParser.Member_path_elemContext e : a.hierarchical_id().member_path_elem())
				if (e.function_parameter_list() != null)
					PSSMessage.Error("PSS 3.1 Section 11.3.1.2 (d)", PSSUnsupportedScan.located(a, "The left side of an"
							+ " initializer shall be an attribute of the traversed action type: '"
							+ PSSUnsupportedScan.sourceText(a.hierarchical_id()) + "' calls a function: '" + text + "'"));
			PSSMemberPathElemExpression head;
			PSSExpression rhs;
			PSSScope.Context outer = m_context;
			try {
				m_context = PSSScope.Context.ACTION_INIT_TARGET;
				head = (PSSMemberPathElemExpression) visit(a.hierarchical_id());
				m_context = PSSScope.Context.ACTION_INITIALIZER;
				rhs = (PSSExpression) visit(a.expression());
			} finally {
				m_context = outer;
			}
			list.add(new PSSActionInitializer(new PSSRefPathExpression(null, head, null, null), rhs,
					PSSUnsupportedScan.located(a, ""), text));
		}
		return list;
	}

	/**
	 * Checks the left side of each initializer of list against the traversed action type,
	 * also for a statement that is never evaluated: PSS 3.1 Section 11.3.1.2 d), an
	 * attribute of the type; e), one that pre_solve can access, which an input, an output
	 * or an action handle is not (Section 13.4.12); Section 9.1.5, comp is assigned by the
	 * solve; Section 17.4, an attribute that accessor, the type the initializer is written
	 * in, may access. A name after a struct field that is not indexed is checked against
	 * the struct type.
	 */
	private static void checkInitializerTargets(PSSParser.Action_initializer_listContext list, PSSActionModel type,
			PSSModel accessor) {
		for (PSSParser.Action_initializerContext a : list.action_initializer()) {
			List<PSSParser.Member_path_elemContext> elems = a.hierarchical_id().member_path_elem();
			String id = elems.get(0).path_identifier().getText();
			String text = PSSUnsupportedScan.sourceText(a);
			String name = type.getId();
			if (id.equals("comp") && elems.size() == 1)
				PSSMessage.Error("PSS 3.1 Section 9.1.5", PSSUnsupportedScan.located(a, "The comp field is assigned as"
						+ " part of the solve and may not be assigned by the user: '" + text + "'"));
			String what = null;
			for (PSSFlowRefModel ref : type.getFlowref())
				if (ref.getId().equals(id))
					what = ref.isOutput() ? "the output" : "the input";
			if (what == null && type.declaresActionHandle(id))
				what = "an action handle";
			if (what != null)
				PSSMessage.Error("PSS 3.1 Section 11.3.1.2 (e)", PSSUnsupportedScan.located(a, "Only fields of '"
						+ name + "' that pre_solve can access can be initialized: '" + id + "' is " + what + " of '"
						+ name + "', a handle-type field that is null until the solve (PSS 3.1 Section 13.4.12): '"
						+ text + "'"));
			String path = id;
			PSSModel owner = type;
			for (int i = 0; ; i++) {
				String elem = elems.get(i).path_identifier().getText();
				if (i > 0)
					path += "." + elem;
				if (!owner.declaresField(elem) && !(i == 0 && elem.equals("comp")))
					PSSMessage.Error("PSS 3.1 Section 11.3.1.2 (d)", PSSUnsupportedScan.located(a, "The left side of an"
							+ " initializer shall be an attribute of the traversed action type: '" + path
							+ "' is not a field of '" + (i == 0 ? name : owner.getId()) + "': '" + text + "'"));
				PSSAccess denied = owner.deniedAccess(elem, accessor);
				if (denied != null)
					PSSMessage.Error(denied.rule(), PSSUnsupportedScan.located(a, denied.message(path, elem, owner,
							accessor)));
				if (i == 0 && elem.equals("comp"))
					PSSMessage.Error("PSS 3.1 Section 11.3.1.2 (d)", PSSUnsupportedScan.located(a, "The left side of an"
							+ " initializer shall be an attribute of the traversed action type: '"
							+ PSSUnsupportedScan.sourceText(a.hierarchical_id()) + "' is a field of the component of '"
							+ name + "': '" + text + "'"));
				if (i + 1 == elems.size() || !elems.get(i).expression().isEmpty())
					break;
				PSSModel next = owner.fieldType(elem);
				if (next instanceof PSSDataTypeModel)
					next = ((PSSDataTypeModel) next).resolve();
				if (!(next instanceof PSSStructModel))
					break;
				owner = next;
			}
		}
	}

	/**
	 * Runs the checks of the action initializer lists, once every declaration of the
	 * model is known, and stops at the first that fails.
	 */
	public void checkActionInitializers() {
		for (Runnable check : m_initializer_checks)
			check.run();
	}

	/**
	 * An action handle declaration with an initializer list, 'A h {.f = e}, g[2];': a
	 * declaration without one is an attr_field, as visitData_declaration reads it. Each
	 * traversal of h applies the list (PSS 3.1 Section 11.3.1.1 b) i)).
	 */
	@Override
	@SuppressWarnings("unchecked")
	public Object visitAction_handle_declaration(PSSParser.Action_handle_declarationContext ctx) {
		PSSParser.Type_identifierContext t = ctx.action_type_identifier().type_identifier();
		rejectTemplateInstances(t.type_identifier_elem());
		annotationAsDataType(t);
		PSSDataTypeModel type = new PSSDataTypeModel(root, t.getText(), lexical());
		declare(type);
		PSSDataDeclModel decl = new PSSDataDeclModel(type);
		for (PSSParser.Action_handle_instanceContext h : ctx.action_instantiation().action_handle_instance()) {
			PSSParser.Action_handle_single_instanceContext single = h.action_handle_single_instance();
			PSSParser.Action_handle_array_instanceContext array = h.action_handle_array_instance();
			String id = (single != null ? single.action_identifier() : array.action_identifier()).getText();
			m_plain_field_ids.computeIfAbsent(root, r -> new HashSet<String>()).add(id);
			declareFieldId(id);
			PSSExpression array_dim = null;
			if (array != null) {
				PSSUnsupportedScan.rejectLrm(array);
				array_dim = (PSSExpression) visit(array.array_dim(0).constant_expression());
				rejectArraySize(ctx, array.array_dim(0).constant_expression(), array_dim, "the array '" + id + "'");
			}
			PSSDataInstModel inst = new PSSDataInstModel(id, array_dim, null);
			inst.setWhere(PSSUnsupportedScan.located(h, ""));
			if (single != null && single.action_initializer_list() != null) {
				PSSParser.Action_initializer_listContext list = single.action_initializer_list();
				PSSModel accessor = root;
				inst.setActionInitializers((List<PSSActionInitializer>) visit(list));
				m_initializer_checks.add(() -> {
					PSSModel action = type.resolve();
					if (action instanceof PSSActionModel)
						checkInitializerTargets(list, (PSSActionModel) action, accessor);
					else
						PSSMessage.Error("PSS 3.1 Section 11.3.1.2 (d)", PSSUnsupportedScan.located(single,
								"An initializer list initializes the attributes of an action: '" + t.getText()
										+ "' is not an action type: '" + PSSUnsupportedScan.sourceText(ctx) + "'"));
				});
			}
			decl.addDataInst(inst);
		}
		PSSAttrField field = new PSSAttrField(false, decl);
		root.addAttrField(field);
		// The declaration has no access modifier of its own (PSS 3.1 Annex B.2), so only
		// a block access modifier applies to it.
		declareAccess(decl.ids(), null);
		return field;
	}

	@Override
	public Object visitAction_handle_array_instance(PSSParser.Action_handle_array_instanceContext ctx) {
		PSSUnsupportedScan.rejectLrm(ctx);
		return null;
	}

	/**
	 * Declares an annotation type (PSS 3.1 Section 7.13). PSSGen recognizes no annotation
	 * type and disregards every annotation, so only the rules of the declaration are
	 * checked: its super type is an annotation type and its attributes are of plain-data
	 * type. Both name types that may be declared later, so checkAnnotations checks them.
	 */
	@Override
	public Object visitAnnotation_declaration(PSSParser.Annotation_declarationContext ctx) {
		rejectTemplate(ctx, ctx.template_param_decl_list());
		String id = ctx.identifier().getText();
		PSSAnnotationModel node = new PSSAnnotationModel(id);
		declare(node);
		m_annotation_ids.add(id);

		PSSModel scope = root;
		PSSLexicalScope lex = lexical();
		if (ctx.annotation_super_spec() != null) {
			PSSParser.Type_identifierContext type = ctx.annotation_super_spec().type_identifier();
			m_annotation_checks.add(() -> {
				if (!(scope.findDeclaration(type.getText(), lex) instanceof PSSAnnotationModel))
					PSSMessage.Error("PSS 3.1 Section 7.13", PSSUnsupportedScan.located(type,
						"the super type '" + type.getText() + "' of annotation '" + id + "' shall be an annotation type"));
			});
		}
		annotationBody(id, ctx.annotation_body_item());
		return node;
	}

	/**
	 * Checks the attributes among the items of annotation type id. A compile assert is
	 * visited as in the other scopes, so that what the visitor rejects in its expression
	 * is rejected here too.
	 */
	private void annotationBody(String id, List<PSSParser.Annotation_body_itemContext> items) {
		for (PSSParser.Annotation_body_itemContext item : items) {
			PSSParser.Annotation_body_itemContext annotated = item;
			while (annotated.annotation_body_item() != null) {
				visit(annotated.annotation_usage());
				annotated = annotated.annotation_body_item();
			}
			if (annotated.annotation_attr_field() != null)
				annotationAttribute(id, annotated.annotation_attr_field());
			else if (annotated.compile_assert_stmt() != null)
				visit(annotated.compile_assert_stmt());
			else if (annotated.annotation_body_compile_if() != null)
				visit(annotated.annotation_body_compile_if());
		}
	}

	/**
	 * Checks that an attribute of annotation type id is of plain-data type or a
	 * collection thereof (PSS 3.1 Section 7.13, a) of the list after Syntax 19).
	 */
	private void annotationAttribute(String id, PSSParser.Annotation_attr_fieldContext field) {
		PSSParser.Data_declarationContext decl = field.data_declaration();
		rejectWidths(decl.data_type());
		List<String> names = new ArrayList<String>();
		boolean reference = !plainDataNames(decl.data_type(), names);
		PSSModel scope = root;
		PSSLexicalScope lex = lexical();
		m_annotation_checks.add(() -> {
			boolean plain = !reference;
			for (String name : names)
				plain &= namesPlainData(scope.findDeclaration(name, lex));
			if (!plain)
				PSSMessage.Error("PSS 3.1 Section 7.13", PSSUnsupportedScan.located(field,
					"annotation attribute '" + decl.data_instantiation(0).identifier().getText() + "' of '" + id
					+ "' shall be of plain-data type"));
		});
	}

	/**
	 * Stops at the first two-bound width or width written as the number 0 in t, a type
	 * that is not visited: both are errors wherever they are written (PSS 3.1 Section
	 * 7.2.1). No other width of such a type is evaluated.
	 */
	private static void rejectWidths(ParseTree t) {
		if (t instanceof PSSParser.Integer_typeContext) {
			PSSParser.Integer_typeContext type = (PSSParser.Integer_typeContext) t;
			if (type.number() != null)
				rejectTwoBoundWidth(type);
			if (type.constant_expression() != null && type.constant_expression().getText().equals("0"))
				checkedWidth(type, new PSSIntVal(BigInteger.ZERO));
		}
		for (int i = 0; i < t.getChildCount(); i++)
			rejectWidths(t.getChild(i));
	}

	/**
	 * Adds to names the names of the types that type is made of, the element, key and
	 * value types of a collection included, and returns false when one of them is a
	 * reference type, which is no plain-data type whatever it refers to.
	 */
	private static boolean plainDataNames(PSSParser.Data_typeContext type, List<String> names) {
		if (type.reference_type() != null)
			return false;
		if (type.type_identifier() != null) {
			names.add(type.type_identifier().getText());
		} else if (type.scalar_data_type() != null) {
			if (type.scalar_data_type().enum_type() != null)
				names.add(type.scalar_data_type().enum_type().enum_type_identifier().getText());
		} else {
			ParserRuleContext collection = (ParserRuleContext) type.collection_type().getChild(0);
			for (PSSParser.Data_typeContext element : collection.getRuleContexts(PSSParser.Data_typeContext.class)) {
				if (!plainDataNames(element, names))
					return false;
			}
		}
		return true;
	}

	/**
	 * True when a type name resolves to a plain-data type (PSS 3.1 Section 7.1), a struct
	 * or an enum type. A name that resolves to nothing is left to the uses of the type,
	 * as for any field.
	 */
	private static boolean namesPlainData(PSSModel type) {
		if (type instanceof PSSStructModel)
			return ((PSSStructModel) type).getStructKind().isStruct();
		return type == null || type instanceof PSSEnumModel;
	}

	/**
	 * Stops when type, written where a data type stands, names an annotation type, which
	 * is no data type (PSS 3.1 Section 7.13). The name is resolved in checkAnnotations:
	 * a nearer data type of that name may be declared after the use (PSS 3.1 Section
	 * 18.2), and a type that is never used is reported too.
	 */
	private void annotationAsDataType(PSSParser.Type_identifierContext type) {
		PSSModel scope = root;
		PSSLexicalScope lex = lexical();
		m_annotation_checks.add(() -> {
			if (namesAnnotation(scope, lex, type))
				PSSMessage.Error("PSS 3.1 Section 7.13",
					PSSUnsupportedScan.located(type, PSSAnnotationModel.notADataType(type.getText())));
		});
	}

	/**
	 * True when type, resolved in scope from the lexical scope lex, is an annotation type. Only a name that ends in
	 * the name of a declared annotation type is resolved, so that a model without
	 * annotations resolves no type name before its uses do.
	 */
	private boolean namesAnnotation(PSSModel scope, PSSLexicalScope lex, PSSParser.Type_identifierContext type) {
		List<PSSParser.Type_identifier_elemContext> elems = type.type_identifier_elem();
		if (!m_annotation_ids.contains(elems.get(elems.size() - 1).identifier().getText()))
			return false;
		return scope.findDeclaration(type.getText(), lex) instanceof PSSAnnotationModel;
	}

	/**
	 * Runs the checks of the annotation declarations of the model, once every
	 * declaration of it is known, and stops at the first that fails.
	 */
	public void checkAnnotations() {
		for (Runnable check : m_annotation_checks)
			check.run();
	}

	/**
	 * Stops when elem, the element type of the template array ctx, is a component,
	 * action, or flow or resource object type, for which PSS 3.1 Section 7.9.2 does not
	 * allow the template array syntax. A flow or resource object array may be a field of
	 * a flow or resource object; checkObjectFields requires the same kind. The message names the declaration to write instead
	 * where one is legal, arrayHint. The name is resolved in checkArrayElementTypes, as
	 * the type may be declared after the use (PSS 3.1 Section 18.2).
	 */
	private void templateArrayElement(PSSParser.Array_typeContext ctx, PSSDataTypeModel elem) {
		PSSModel scope = root;
		boolean in_object = scope instanceof PSSStructModel && ((PSSStructModel) scope).getStructKind().isObject();
		m_array_checks.add(() -> {
			PSSModel type = elem.resolve();
			String kind;
			if (type instanceof PSSComponentModel)
				kind = "component";
			else if (type instanceof PSSActionModel)
				kind = "action";
			else if (type instanceof PSSStructModel && ((PSSStructModel) type).getStructKind().isObject() && !in_object)
				kind = ((PSSStructModel) type).getStructKind().toString();
			else
				return;
			String t = ctx.data_type().getText();
			String hint = arrayHint(ctx, scope, kind, t);
			PSSMessage.Error("PSS 3.1 Section 7.9.2", PSSUnsupportedScan.located(ctx, "the template array syntax cannot be used for "
				+ kind + " type '" + t + "'" + (hint == null ? "" : "; " + hint)));
		});
	}

	/**
	 * The declaration that replaces the template array ctx of element type t, a type of
	 * the given kind, declared in scope, or null where PSS 3.1 allows none. A field takes
	 * the square array syntax for a component array in a component (Section 9.1.4), an
	 * action handle array in an action (Section 11.3.1.1), and an input or output flow
	 * object array or a lock or share resource object array in an action (Sections 9.3.4,
	 * 9.4.2). A field of a component or action may hold component references instead, and
	 * a procedural variable, a function parameter or return type references of any kind
	 * (Section 7.10.1 a)); a field of a struct or of a flow or resource object holds none.
	 */
	private static String arrayHint(PSSParser.Array_typeContext ctx, PSSModel scope, String kind, String t) {
		String n = ctx.array_size_expression().getText();
		String ref = "write the reference type 'array<ref " + t + "," + n + ">'";
		ParserRuleContext decl = ctx.getParent();
		while (decl instanceof PSSParser.Data_typeContext || decl instanceof PSSParser.Collection_typeContext
				|| decl instanceof PSSParser.Array_typeContext || decl instanceof PSSParser.List_typeContext
				|| decl instanceof PSSParser.Map_typeContext || decl instanceof PSSParser.Set_typeContext)
			decl = decl.getParent();
		if (!(decl instanceof PSSParser.Data_declarationContext))
			return ref;
		ParserRuleContext field = decl.getParent();
		boolean plain = field instanceof PSSParser.Attr_fieldContext
				&& ((PSSParser.Attr_fieldContext) field).rand_or_static_const() == null
			|| field instanceof PSSParser.Component_data_declarationContext
				&& ((PSSParser.Component_data_declarationContext) field).component_data_decl_qualifier() == null;
		if (!plain)
			return null;
		boolean in_component = scope instanceof PSSComponentModel;
		boolean in_action = scope instanceof PSSActionModel;
		String names = squareNames((PSSParser.Data_declarationContext) decl, n);
		if (ctx.getParent().getParent().getParent() == decl && names != null) {
			String square = t + " " + names;
			if (kind.equals("component") && in_component || kind.equals("action") && in_action)
				return "declare '" + square + "'";
			if (kind.equals("resource") && in_action)
				return "declare 'lock " + square + "' or 'share " + square + "'";
			if (!kind.equals("component") && !kind.equals("action") && in_action)
				return "declare 'input " + square + "' or 'output " + square + "'";
		}
		return kind.equals("component") && (in_component || in_action) ? ref : null;
	}

	/**
	 * The names decl declares, each with the size n in the square array syntax, as
	 * 'a[n], b[n]'; null when a name has a dimension or an initial value of its own, which
	 * the square array declaration of the element type would not keep.
	 */
	private static String squareNames(PSSParser.Data_declarationContext decl, String n) {
		StringBuilder names = new StringBuilder();
		for (PSSParser.Data_instantiationContext d : decl.data_instantiation()) {
			if (d.getChildCount() != 1)
				return null;
			if (names.length() > 0)
				names.append(", ");
			names.append(d.identifier().getText()).append('[').append(n).append(']');
		}
		return names.toString();
	}

	/**
	 * Runs the checks of the template array element types of the model, once every
	 * declaration of it is known, and stops at the first that fails.
	 */
	public void checkArrayElementTypes() {
		for (Runnable check : m_array_checks)
			check.run();
	}

	/**
	 * Runs the checks of the activity labels that have the name of a field of their
	 * action, once every declaration of the model is known, and stops at the first that
	 * fails (PSS 3.1 Section 11.8.2).
	 */
	public void checkLabelNames() {
		for (Runnable check : m_label_checks)
			check.run();
	}

	/**
	 * Annotation usages are disregarded (PSS 3.1 Section 7.13), but a two-bound width or
	 * a width of zero in one of their parameters is an error as anywhere else (Section
	 * 7.2.1).
	 */
	@Override
	public Object visitAnnotation_usage(PSSParser.Annotation_usageContext ctx) {
		rejectWidths(ctx);
		return null;
	}

	/**
	 * Stops on a template type declaration (PSS 3.1 Section 10.2). A parameter of the
	 * monitor or numeric category is reported on its own, as the scan does, when the
	 * list is visited.
	 */
	private void rejectTemplate(ParserRuleContext decl, PSSParser.Template_param_decl_listContext list) {
		if (list == null)
			return;
		PSSUnsupportedScan.rejectLrm(decl);
		visit(list);
	}

	/** Stops on a template type instantiation (PSS 3.1 Section 10.4) among elems. */
	private static void rejectTemplateInstances(List<PSSParser.Type_identifier_elemContext> elems) {
		for (PSSParser.Type_identifier_elemContext elem : elems)
			PSSUnsupportedScan.rejectLrm(elem);
	}

	@Override
	public Object visitAbstract_monitor_declaration(PSSParser.Abstract_monitor_declarationContext ctx) {
		PSSUnsupportedScan.rejectLrm(ctx);
		return null;
	}

	@Override
	public Object visitMonitor_declaration(PSSParser.Monitor_declarationContext ctx) {
		PSSUnsupportedScan.rejectLrm(ctx);
		return null;
	}

	@Override
	public Object visitCover_stmt(PSSParser.Cover_stmtContext ctx) {
		PSSUnsupportedScan.rejectLrm(ctx);
		return null;
	}

	@Override
	public Object visitProcedural_randomization_stmt(PSSParser.Procedural_randomization_stmtContext ctx) {
		PSSUnsupportedScan.rejectLrm(ctx);
		return null;
	}

	@Override
	public Object visitProcedural_yield_stmt(PSSParser.Procedural_yield_stmtContext ctx) {
		PSSUnsupportedScan.rejectLrm(ctx);
		return null;
	}

	// Only the branch that the condition of a compile if selects may be read (PSS 3.1
	// Section 19.1.2). PSSGen does not evaluate the condition, so every compile if is
	// reported.
	@Override
	public Object visitPackage_body_compile_if(PSSParser.Package_body_compile_ifContext ctx) {
		PSSUnsupportedScan.rejectLrm(ctx);
		return null;
	}

	@Override
	public Object visitAction_body_compile_if(PSSParser.Action_body_compile_ifContext ctx) {
		PSSUnsupportedScan.rejectLrm(ctx);
		return null;
	}

	@Override
	public Object visitComponent_body_compile_if(PSSParser.Component_body_compile_ifContext ctx) {
		PSSUnsupportedScan.rejectLrm(ctx);
		return null;
	}

	@Override
	public Object visitStruct_body_compile_if(PSSParser.Struct_body_compile_ifContext ctx) {
		PSSUnsupportedScan.rejectLrm(ctx);
		return null;
	}

	@Override
	public Object visitMonitor_body_compile_if(PSSParser.Monitor_body_compile_ifContext ctx) {
		PSSUnsupportedScan.rejectLrm(ctx);
		return null;
	}

	@Override
	public Object visitProcedural_compile_if(PSSParser.Procedural_compile_ifContext ctx) {
		PSSUnsupportedScan.rejectLrm(ctx);
		return null;
	}

	@Override
	public Object visitConstraint_body_compile_if(PSSParser.Constraint_body_compile_ifContext ctx) {
		PSSUnsupportedScan.rejectLrm(ctx);
		return null;
	}

	@Override
	public Object visitCovergroup_body_compile_if(PSSParser.Covergroup_body_compile_ifContext ctx) {
		PSSUnsupportedScan.rejectLrm(ctx);
		return null;
	}

	@Override
	public Object visitOverride_compile_if(PSSParser.Override_compile_ifContext ctx) {
		PSSUnsupportedScan.rejectLrm(ctx);
		return null;
	}

	@Override
	public Object visitAnnotation_body_compile_if(PSSParser.Annotation_body_compile_ifContext ctx) {
		PSSUnsupportedScan.rejectLrm(ctx);
		return null;
	}

	@Override
	public Object visitAttr_field(PSSParser.Attr_fieldContext ctx) {
		boolean rand = ctx.rand_or_static_const() != null && ctx.rand_or_static_const().getText().equals("rand");
		if (rand && ctx.data_declaration().data_type().reference_type() != null)
			PSSMessage.Error("PSS 3.1 Section 7.1", PSSUnsupportedScan.located(ctx,
					"A field of a reference type shall not be declared rand; a reference is not randomizable: '"
							+ PSSUnsupportedScan.sourceText(ctx) + "'"));
		if (rand && !randomizable(ctx.data_declaration().data_type()))
			PSSMessage.Error("PSS 3.1 Section 7.1", PSSUnsupportedScan.located(ctx,
					"A field of a non-randomizable type shall not be declared rand; maps and sets, and arrays and lists"
							+ " of them, are not randomizable (PSS 3.1 Section 7.9.1): '" + ctx.getText() + "'"));

		PSSDataDeclModel decl = (PSSDataDeclModel) visit(ctx.data_declaration());
		// PSS 3.1 Section 18.3: a static const is a static member of the type; it also
		// stays readable through an instance, as a field that is not random.
		if (ctx.rand_or_static_const() != null && !rand)
			decl.declStatic(root, lexical());
		else
			objectField(ctx, ctx.data_declaration().data_type());
		PSSAttrField attrfield = new PSSAttrField(rand, decl);
		root.addAttrField(attrfield);
		declareAccess(decl.ids(), ctx.access_modifier());

		return attrfield;
	}

	/**
	 * PSS 3.1 Section 7.9.1: maps and sets are non-randomizable, and so is an array or list
	 * of them. A type named by a type identifier, such as a typedef, is taken as written.
	 */
	private static boolean randomizable(PSSParser.Data_typeContext t) {
		PSSParser.Collection_typeContext c = t.collection_type();
		if (c == null)
			return true;
		if (c.map_type() != null || c.set_type() != null)
			return false;
		return randomizable(c.array_type() != null ? c.array_type().data_type() : c.list_type().data_type());
	}

	@Override
	public Object visitActivity_data_field(PSSParser.Activity_data_fieldContext ctx) {
		objectField(ctx, ctx.data_declaration().data_type());
		return super.visitActivity_data_field(ctx);
	}

	/** PSS 3.1 Section 18.1.1.1 b): a const field of a package is a static constant. */
	@Override
	public Object visitConst_field_declaration(PSSParser.Const_field_declarationContext ctx) {
		PSSDataDeclModel decl = (PSSDataDeclModel) visit(ctx.data_declaration());
		decl.declStatic(root, lexical());
		return decl;
	}

	@Override
	public Object visitData_declaration(PSSParser.Data_declarationContext ctx) {
		TypeSpec type = (TypeSpec) visit(ctx.data_type());
		PSSModel data_type = type.model;
		declare(data_type);

		PSSDataDeclModel data_decl = new PSSDataDeclModel(data_type);

		checkDomainBounds(ctx);
		boolean plain = declaresPlainFields(ctx);
		boolean domain = type.hasDomain();
		for (int i = 0; i < ctx.data_instantiation().size(); i++) {
			PSSParser.Data_instantiationContext data_inst = ctx.data_instantiation(i);

			String id = data_inst.identifier().getText();
			if (plain)
				m_plain_field_ids.computeIfAbsent(root, r -> new HashSet<String>()).add(id);
			// The scan reports every field of more than one dimension before the model is
			// built, a component instance array with a label of its own; this check, which
			// does not know the component types, gives any such field the array label.
			PSSUnsupportedScan.rejectLrm(data_inst);
			declareFieldId(id);
			PSSExpression array_dim = null;
			if (!data_inst.array_dim().isEmpty()) {
				array_dim = (PSSExpression) visit(data_inst.array_dim(0).constant_expression());
				rejectArraySize(ctx.getParent() != null ? ctx.getParent() : ctx, data_inst.array_dim(0).constant_expression(),
					array_dim, "the array '" + id + "'");
			}

			PSSExpression const_expression = null;
			if (data_inst.constant_expression() != null) {
				const_expression = (PSSExpression) visit(data_inst.constant_expression());
			}

			if (domain && array_dim == null) {
				// PSS 3.1 Section 7.2.1 d): the domain belongs to the type, so it constrains
				// every field declared with it. Each field gets its own domain items, as an
				// open-ended item holds the field it constrains.
				TypeSpec field_type = i == 0 ? type : (TypeSpec) visit(ctx.data_type());
				PSSMemberPathElemExpression variable = new PSSMemberPathElemExpression(id, PSSScope.Context.MEMBER_CONSTRAINT);
				for (PSSConstraint c : domainConstraints(field_type, variable, PSSUnsupportedScan.located(data_inst, "")))
					root.addConstraint(c);
			} else if (array_dim == null && (type.model instanceof PSSSetModel || type.model instanceof PSSMapModel)) {
				// The elements of a set, and the keys and values of a map, each have the type
				// of an element, key or value.
				PSSMemberPathElemExpression coll = new PSSMemberPathElemExpression(id, PSSScope.Context.MEMBER_CONSTRAINT);
				if (type.key != null) {
					String index = "$index";
					root.addConstraint(at(data_inst, new PSSForeachConstraint(null, coll, index, domainConstraints(
							(TypeSpec) visit(type.key), new PSSMemberPathElemExpression(index, PSSScope.Context.MEMBER_CONSTRAINT),
							PSSUnsupportedScan.located(data_inst, "")))));
				}
				if (type.element != null) {
					String iterator = "$element";
					root.addConstraint(at(data_inst, new PSSForeachConstraint(iterator, coll, null, domainConstraints(
							(TypeSpec) visit(type.element), new PSSMemberPathElemExpression(iterator, PSSScope.Context.MEMBER_CONSTRAINT),
							PSSUnsupportedScan.located(data_inst, "")))));
				}
			} else if (domain || type.element != null) {
				// The elements of an array field 'T x[N]', or of an array or list type whose
				// element type has a domain, each have the type of an element.
				TypeSpec elem_type = (TypeSpec) visit(domain ? ctx.data_type() : type.element);
				String index = "$index";
				PSSMemberPathElemExpression element = new PSSMemberPathElemExpression(id, null,
						new PSSMemberPathElemExpression(index, PSSScope.Context.MEMBER_CONSTRAINT),
						PSSScope.Context.MEMBER_CONSTRAINT);
				root.addConstraint(at(data_inst, new PSSForeachConstraint(null,
						new PSSMemberPathElemExpression(id, PSSScope.Context.MEMBER_CONSTRAINT), index,
						domainConstraints(elem_type, element, PSSUnsupportedScan.located(data_inst, "")))));
			}

			PSSDataInstModel inst = new PSSDataInstModel(id, array_dim, const_expression);
			inst.setWhere(PSSUnsupportedScan.located(data_inst, ""));
			data_decl.addDataInst(inst);

		}
		return data_decl;
	}

	/**
	 * Stops the run for ctx, a construct that the calling visit method does not
	 * implement. The error is the line that PSSUnsupportedScan prints for such a
	 * construct: where ctx starts, the calling method and the text of ctx.
	 */
	private static void unsupported(ParserRuleContext ctx) {
		String method = Thread.currentThread().getStackTrace()[2].getMethodName();
		PSSMessage.Error("UNSUPPORTED", PSSUnsupportedScan.located(ctx,
			"PSSGenVisitor." + method + "(): Syntax is not yet supported: '" + ctx.getText() + "'"));
	}

	/** c, located where ctx starts: a constraint that the declaration at ctx stands for. */
	private static PSSConstraint at(ParserRuleContext ctx, PSSConstraint c) {
		c.setWhere(PSSUnsupportedScan.located(ctx, ""));
		return c;
	}

	/**
	 * The constraints that keep target in the domain of type.
	 *
	 * @param where the location of the field declared with the type, as "file:line:col: " or ""
	 */
	private static List<PSSConstraint> domainConstraints(TypeSpec type, PSSExpression target, String where) {
		List<PSSConstraint> constraints = new ArrayList<PSSConstraint>();
		if (type.ranges != null)
			constraints.add(new PSSExpressionConstraint(new PSSInExpression(target, type.ranges)));
		for (PSSExpression item : type.open_ended) {
			item.setLeftExpression(target);
			constraints.add(new PSSExpressionConstraint(item));
		}
		for (PSSConstraint c : constraints)
			c.setWhere(where);
		return constraints;
	}

	/**
	 * PSS 3.1 Section 4.2: in a given namespace, identifiers shall be unique; data fields,
	 * flow-object and resource-object references of a type share its namespace.
	 */
	private void declareFieldId(String id) {
		if (!m_field_ids.computeIfAbsent(root, r -> new HashSet<String>()).add(id))
			PSSMessage.Error("PSS 3.1 Section 4.2", "'" + id + "' is declared more than once in '" + root.getId() + "'");
	}

	/** The identifier when ctx is a name, in parentheses or not, without qualifier, path, index or call; else null. */
	private static String bareIdentifier(PSSParser.ExpressionContext ctx) {
		// Parentheses do not qualify a name: (A) is the same reference as A.
		while (ctx.primary() != null && ctx.primary().paren_expr() != null)
			ctx = ctx.primary().paren_expr().expression();
		if (ctx.primary() == null || ctx.primary().ref_path() == null)
			return null;
		String text = ctx.primary().ref_path().getText();
		return text.matches("[A-Za-z_][A-Za-z0-9_]*") ? text : null;
	}

	/**
	 * PSS 3.1 Section 4.7: the characters of a quoted string literal, each escape
	 * sequence of Table 4 converted to the one character it stands for.
	 *
	 * @param text the literal with its quotes
	 * @return the string without the quotes
	 */
	private static String quotedString(String text) {
		String body = text.substring(1, text.length() - 1);
		StringBuilder sb = new StringBuilder();
		for (int i = 0; i < body.length(); i++) {
			char c = body.charAt(i);
			if (c != '\\') {
				sb.append(c);
				continue;
			}
			// the lexer puts a character after every backslash
			char e = body.charAt(++i);
			switch (e) {
			case '\'': case '"': case '?': case '\\': sb.append(e); break;
			case 'a': sb.append((char) 0x07); break;
			case 'b': sb.append((char) 0x08); break;
			case 'f': sb.append((char) 0x0C); break;
			case 'n': sb.append((char) 0x0A); break;
			case 'r': sb.append((char) 0x0D); break;
			case 't': sb.append((char) 0x09); break;
			case 'v': sb.append((char) 0x0B); break;
			default:
				if (i + 2 < body.length() && isOctal(e) && isOctal(body.charAt(i + 1)) && isOctal(body.charAt(i + 2))) {
					sb.append((char) Integer.parseInt(body.substring(i, i + 3), 8));
					i += 2;
				} else {
					PSSMessage.Error("PSS 3.1 Section 4.7", "illegal escape sequence '\\" + e + "' in string literal " + text);
				}
			}
		}
		return sb.toString();
	}

	/**
	 * The index in body, the text of a valid quoted string literal without its quotes, of
	 * the character or escape sequence that gives character k of the string (quotedString);
	 * the length of body when k is the length of the string.
	 */
	private static int rawIndex(String body, int k) {
		int i = 0;
		for (int n = 0; n < k; n++)
			i += body.charAt(i) != '\\' ? 1 : "'\"?\\abfnrtv".indexOf(body.charAt(i + 1)) >= 0 ? 2 : 4;
		return i;
	}

	private static boolean isOctal(char c) {
		return c >= '0' && c <= '7';
	}
}
