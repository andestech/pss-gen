package pssgen.model;

/**
 * This is an enumeration of exec_kind. See PSS 3.1 Section 20.1.2 for more
 * details.
 */
public enum PSSExecKind {

    /** pre_solve */
    pre_solve,

    /** post_solve */
    post_solve,

    /** body */
    body,

    /** header */
    header,

    /** declaration */
    declaration,

    /** run_start */
    run_start,

    /** run_end */
    run_end,

    /** init_down */
    init_down,

    /** init_up */
    init_up

}