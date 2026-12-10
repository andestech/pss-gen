//
// B.12 Template types
//


grammar PSS_template;

template_param_decl_list
	: '<' template_param_decl (',' template_param_decl )* '>'
;

template_param_decl
	: type_param_decl
	| value_param_decl
;

type_param_decl
	: generic_type_param_decl
	| category_type_param_decl
;

generic_type_param_decl
	: 'type' identifier ('=' type_identifier)?
;

category_type_param_decl
	: type_category identifier type_restriction? ('=' type_identifier)?
;

type_restriction
	: ':' type_identifier
;

// PSS 3.1 lists type_category, ref_type_category and plain_type_category with the
// data types (Annex B.13). Template type parameters use the first, function parameters
// the other two.
type_category
	: ref_type_category
	| plain_type_category
;

ref_type_category
	: 'action'
	| 'monitor'
	| 'component'
	| object_kind
;

plain_type_category
	: 'struct'
	| 'numeric'
;

value_param_decl
	: data_type identifier ('=' constant_expression)?
;

template_param_value_list
	: '<' (template_param_value (',' template_param_value)*)? '>'
;

template_param_value
	: constant_expression
	| data_type
;


	



