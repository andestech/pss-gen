package pssgen.model;

import java.util.List;
import java.util.stream.Collectors;

import pssgen.inst.PSSFunctionInst;
import pssgen.inst.PSSInst;
import pssgen.proc.PSSProcStmt;
import pssgen.util.PSSMessage;
import pssgen.value.PSSVal;

/**
 * A {@code PSSFunctionModel} is a definition of a PSS native function.
 */
public class PSSFunctionModel extends PSSModel {

    /** the function availability (optional, see PSS 3.1 Section 20.3.1) */
    PSSPlatformQualifier m_platform_qualifier;

    /** indicates if this function is pure (see PSS 3.1 Section 20.2.6) */
    boolean m_pure;

    /** the prototype of this function */
    PSSFunctionPrototype m_prototype;

    /** the statements of this function */
    List<PSSProcStmt> m_stmts;

    /** {@code true} if this function is defined */
    boolean m_is_defined;

    /**
     * Constructs this function.
     *
     * @param qualifier the function availability (optional)
     * @param pure      {@code true} if this function is a pure
     * @param prototype the prototype of this function
     * @param stmts     the statements of this function, {@code null} if no
     *                  definition is available
     */
    public PSSFunctionModel(PSSPlatformQualifier qualifier, boolean pure, PSSFunctionPrototype prototype,
            List<PSSProcStmt> stmts) {
        super(prototype.getID());
        m_platform_qualifier = qualifier;
        m_pure = pure;
        m_prototype = prototype;
        m_stmts = stmts;
        m_is_defined = m_stmts != null;

        // PSS 3.1 Section 20.2.6 (a): a pure function returns a value and has no output
        // or inout parameter; it may have no parameter at all. A parameter without a
        // direction is an input (PSS 3.1 Section 20.3.2).
        if (pure) {
            boolean legal = !prototype.getReturnType().isVoid();
            for (PSSFunctionParameter param : prototype.getParameters()) {
                PSSFunctionParameterDir dir = param.getDirection();
                if (PSSFunctionParameterDir.output.equals(dir) || PSSFunctionParameterDir.inout.equals(dir))
                    legal = false;
            }
            if (!legal)
                PSSMessage.Error("PSS 3.1 Section 20.2.6 (a)",
                        "Only non-void functions with no output or inout parameters may be declared pure.");
        }

        // Check PSS 3.1 Sectio 20.2.2
        if (isNative() || isTargetTemplate()) {
            for (PSSFunctionParameter param : prototype.getParameters()) {
                if (param.getDirection() != null)
                    PSSMessage.Error("PSS 3.1 Section 20.2.2",
                            "In the declaration of native functions and target-template functions, direction modifiers shall not be used.");
            }
        }
    }

    /**
     * Constructs this function.
     *
     * @param pure      {@code true} if this function is a pure
     * @param prototype the prototype of this function
     * @param stmts     the statements of this function, {@code null} if no
     *                  definition is available
     */
    public PSSFunctionModel(boolean pure, PSSFunctionPrototype prototype, List<PSSProcStmt> stmts) {
        this(null, pure, prototype, stmts);
    }

    /**
     * Constructs this function.
     *
     * @param pure      {@code true} if this function is a pure
     * @param prototype the prototype of this function
     */
    public PSSFunctionModel(boolean pure, PSSFunctionPrototype prototype) {
        this(null, pure, prototype, null);
    }

    @Override
    public PSSInst declInst(String id, boolean rand) {
        PSSMessage.Fatal(getClass().getSimpleName()
                + "::use declInst(PSSInst, List<PSSVal>) instead of declInst(String, boolean)");
        return null;
    }

    @Override
    public PSSInst declInst(boolean rand) {
        PSSMessage.Fatal(
                getClass().getSimpleName() + "::use declInst(PSSInst, List<PSSVal>) instead of declInst(boolean)");
        return null;
    }

    @Override
    public PSSInst declInst(PSSInst parent_inst, String id, boolean rand) {
        PSSMessage.Fatal(getClass().getSimpleName()
                + "::use declInst(PSSInst, List<PSSVal>) instead of declInst(PSSInst, String, boolean)");
        return null;
    }

    /**
     * Creates an instance of a function invocation.
     *
     * @param parent  the instance containing the definition of this function
     * @param actuals the actual parameters
     * @return the function invocation
     */
    public PSSFunctionInst declInst(PSSInst parent, List<PSSVal> actuals) {
        PSSFunctionInst fi = new PSSFunctionInst(this, actuals);

        // a static function defined in a package may have no parent
        if (parent != null)
            parent.addInst(fi);

        return fi;
    }

    /**
     * Returns the platform qualifier of this function.
     *
     * @return the platform qualifier of this function
     */
    public PSSPlatformQualifier getPlatformQualifier() {
        return m_platform_qualifier;
    }

    /**
     * Returns {@code true} if this function is pure.
     *
     * @return {@code true} if this function is pure
     */
    public boolean isPure() {
        return m_pure;
    }

    /**
     * Returns {@code true} if this function is native.
     *
     * @return {@code true} if this function is native
     */
    public boolean isNative() {
        // Currently, this class only models native PSS functions
        return true;
    }

    /**
     * Returns {@code true} if this function is a target template.
     *
     * @return {@code true} if this function is a target template
     */
    public boolean isTargetTemplate() {
        // Currently, this class only models native PSS functions
        return false;
    }

    /**
     * Returns the prototype of this function.
     *
     * @return the prototype of this function
     */
    public PSSFunctionPrototype getPrototype() {
        return m_prototype;
    }

    /**
     * Returns the function body, which may be {@code null} if the function
     * definition is not specified.
     *
     * @return the function body, or {@code null} if the function definition is not
     *         specified
     */
    public List<PSSProcStmt> getStatements() {
        return m_stmts;
    }

    /**
     * Shadows this function using a specified function: m takes the purity of this
     * function. The prototypes are compared apart, by PSSFunctionPrototype.redeclare,
     * once the widths of their types are known.
     *
     * @param m a function
     */
    public void redeclare(PSSFunctionModel m) {
        // PSS 3.1 Section 20.2.6 (b)
        if (m_pure)
            m.m_pure = true;
        else if (m.m_pure) {
            PSSMessage.Error("PSS 3.1 Section 20.2.6",
                    "A non-pure function shall not be declared as pure in derived types.");
        }
    }

    /**
     * Defines this function.
     *
     * @param stmts the function body of this function
     */
    public void define(List<PSSProcStmt> stmts) {
        m_stmts = stmts;
        m_is_defined = m_stmts != null;
    }

    @Override
    public String getText() {
        return toString();
    }

    @Override
    public String toString() {
        StringBuffer sb = new StringBuffer();
        sb.append(m_pure ? "pure " : "");
        sb.append("function " + m_prototype.toString());
        if (m_stmts != null) {
            sb.append("{\n");
            sb.append(String.join("", m_stmts.stream().map(stmt -> stmt.getText() + ";\n").collect(Collectors.toList())));
            sb.append("}");
        }
        return sb.toString();
    }

}
