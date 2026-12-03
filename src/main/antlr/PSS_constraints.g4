//
// B.14 Constraints
//


grammar PSS_constraints;

// A '(' right after the name makes a declaration generic (PSS 3.1 Section 13.1.2), so
// generic_constraint_declaration comes first: 'constraint c();' and 'constraint c() -x > 0;'
// also derive as a fixed constraint with a call of c, and the first alternative wins.
// Struct and action bodies reach generic constraints only through this rule, package and
// component bodies directly, so that no body derives one twice.
constraint_declaration
	: generic_constraint_declaration
	| 'constraint' constraint_set
	| 'dynamic'? 'constraint' identifier constraint_block
;

// '{ };' reads as an empty block and an empty statement, or as an expression constraint
// on the empty aggregate literal; the block comes first, so that the first alternative,
// which wins where both parse, is the one the LRM means.
constraint_set
	: constraint_block
	| constraint_body_item
;

constraint_block
	: '{' constraint_body_item* '}'
;

constraint_body_item
	: expression_constraint_item
	| foreach_constraint_item
	| forall_constraint_item
	| if_constraint_item
	| implication_constraint_item
	| unique_constraint_item
	| 'default' hierarchical_id '==' constant_expression ';'
	| 'default' 'disable' hierarchical_id ';'
	| dist_directive
	| constraint_body_compile_if
	| soft_constraint_item
	| annotation_usage constraint_body_item
	| stmt_terminator
;

expression_constraint_item
	: expression ';'
;

foreach_constraint_item
	: 'foreach' '(' (iterator_identifier ':')? expression ('[' index_identifier ']')? ')'
	   constraint_set
;

forall_constraint_item
	: 'forall' '(' iterator_identifier ':' type_identifier ('in' ref_path)? ')' constraint_set
;

if_constraint_item
	: 'if' '(' expression ')' constraint_set ('else' constraint_set)?
;

implication_constraint_item
	: expression '->' constraint_set
;

soft_constraint_item
	: 'soft' expression ';'
;

// PSS 3.1 Syntax 64, one ';' after either form. The slice of the first form,
// hierarchical_id [ [ array_slice ] ], is the range subscript that ends the last
// member_path_elem of the hierarchical_id.
unique_constraint_item
	: 'unique' unique_constraint_argument ';'
;

unique_constraint_argument
	: hierarchical_id
	| '{' hierarchical_id_list '}'
;

// A dist list without a weight, dist x in [1, 2];, also reads as an in_expression up
// to the ']', so the SLL pass fails on it and the file is parsed again in LL mode.
dist_directive
	: 'dist' expression 'in' '[' dist_list ']' ';'
;

dist_list
	: dist_item (',' dist_item)*
;

dist_item
	: open_range_value dist_weight?
;

// The weight operators are two adjacent tokens, ':' '=' and ':' '/', so that ':'
// followed by a comment, as in c ? a :/*x*/ b, still lexes as ':' and a comment.
dist_weight
	: ':' '=' {_input.LT(-2).getStopIndex() + 1 == _input.LT(-1).getStartIndex()}?<fail={"requires the ':' and '=' of ':=' to be adjacent"}> expression
	| ':' '/' {_input.LT(-2).getStopIndex() + 1 == _input.LT(-1).getStartIndex()}?<fail={"requires the ':' and '/' of ':/' to be adjacent"}> expression
;

generic_constraint_declaration
	: generic_constraint_bool
	| generic_constraint_value
;

generic_constraint_bool
	: 'static'? 'constraint' identifier generic_constraint_params constraint_set
;

// PSS 3.1 Annex B.14 and Syntax 58 end this form in expression_constraint_item ';', which
// already ends in ';'; Example 139 writes one ';', as here.
generic_constraint_value
	: 'static'? 'constraint' generic_constraint_data_type identifier generic_constraint_params expression_constraint_item
;

generic_constraint_params
	: '(' (generic_constraint_param (',' generic_constraint_param)*)? ')'
;

generic_constraint_param
	: 'const'? generic_constraint_data_type identifier
;

generic_constraint_data_type
	: 'numeric'
	| data_type
;
