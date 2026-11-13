//
// B.16 Behavioral coverage specification
//


grammar PSS_behavioral_coverage;

cover_stmt
	: (label_identifier ':')? 'cover' type_identifier ';'
	| (label_identifier ':')? 'cover' '{' monitor_body_item* '}'
;

monitor_declaration
	: 'monitor' monitor_identifier
	  template_param_decl_list? monitor_super_spec? '{' monitor_body_item* '}'
;

abstract_monitor_declaration
	: 'abstract' monitor_declaration
;

monitor_super_spec
	: ':' type_identifier
;

monitor_body_item
	: monitor_activity_declaration
	| override_declaration
	| monitor_constraint_declaration
	| monitor_field_declaration
	| covergroup_declaration
	| attr_group
	| compile_assert_stmt
	| covergroup_instantiation
	| monitor_body_compile_if
	| annotation_usage monitor_body_item
	| stmt_terminator
;

monitor_field_declaration
	: const_field_declaration
	| action_handle_declaration
	| monitor_handle_declaration
;

monitor_activity_declaration
	: 'activity' '{' monitor_activity_stmt* '}'
;

// A label on 'do T' is taken by monitor_activity_monitor_traversal_stmt, since
// activity_action_traversal_stmt keeps the PSS 2.0 form without a label.
monitor_activity_stmt
	: (label_identifier ':')? labeled_monitor_activity_stmt
	| activity_action_traversal_stmt
	| monitor_activity_monitor_traversal_stmt
	| action_handle_declaration
	| monitor_handle_declaration
	| monitor_activity_constraint_stmt
	| annotation_usage monitor_activity_stmt
	| stmt_terminator
;

labeled_monitor_activity_stmt
	: monitor_activity_sequence_block_stmt
	| monitor_activity_concat_stmt
	| monitor_activity_eventually_stmt
	| monitor_activity_overlap_stmt
	| monitor_activity_schedule_stmt
	| monitor_activity_select_stmt
	| activity_super_stmt
;

monitor_handle_declaration
	: monitor_type_identifier monitor_instantiation ';'
;

monitor_instantiation
	: monitor_identifier array_dim* (',' monitor_identifier array_dim*)*
;

monitor_activity_sequence_block_stmt
	: 'sequence'? '{' monitor_activity_stmt* '}'
;

monitor_activity_concat_stmt
	: 'concat' '{' monitor_activity_stmt* '}'
;

// Syntax 79 ends the statement with ';', Examples 222 and 226 (eventually r;,
// eventually {}) do not; both forms are accepted.
monitor_activity_eventually_stmt
	: 'eventually' monitor_activity_stmt ';'?
;

monitor_activity_overlap_stmt
	: 'overlap' '{' monitor_activity_stmt* '}'
;

monitor_activity_select_stmt
	: 'select' '{' monitor_activity_stmt monitor_activity_stmt monitor_activity_stmt* '}'
;

monitor_activity_schedule_stmt
	: 'schedule' '{' monitor_activity_stmt* '}'
;

// In a monitor activity an action traversal reads the same as a monitor traversal:
// 'r with {...}' and 'r with {...};' parse as the activity_action_traversal_stmt
// that monitor_activity_stmt lists first, for an action handle and a monitor handle
// alike; a labeled 'L: do T ...' parses here.
monitor_activity_monitor_traversal_stmt
	: monitor_identifier ('[' expression ']')* action_initializer_list? monitor_activity_inline_constraints_or_empty
	| (label_identifier ':')? 'do' monitor_type_identifier action_initializer_list? monitor_activity_inline_constraints_or_empty
;

// The in-line constraint is 'with' monitor_constraint_set without a trailing ';'
// (PSS 3.1 Section 16.3.9, Syntax 83, and Section 16.3.1, Syntax 76).
// It takes a constraint_set where PSS 3.1 Annex B.16 allows only a
// monitor_constraint_set; the difference does not show while monitors are rejected
// as a whole.
monitor_activity_inline_constraints_or_empty
	: 'with' constraint_set
	| ';'
;

monitor_activity_constraint_stmt
	: 'constraint' monitor_constraint_set
;

monitor_constraint_declaration
	: 'constraint' monitor_constraint_set
	| 'constraint' identifier monitor_constraint_block
;

monitor_constraint_set
	: monitor_constraint_body_item
	| monitor_constraint_block
;

monitor_constraint_block
	: '{' monitor_constraint_body_item* '}'
;

monitor_constraint_body_item
	: expression_constraint_item
	| foreach_constraint_item
	| forall_constraint_item
	| if_constraint_item
	| implication_constraint_item
	| unique_constraint_item
	| constraint_body_compile_if
	| annotation_usage monitor_constraint_body_item
	| stmt_terminator
;
