-- sqlite3: 3.41.2 (dump made with this version; db/demo-db.sh pins it)
-- cyrodracs demo: the dump of the demo database (playground model v5, section 5).
-- The source of every demo database: db/demo-db.sh build <db> reads it and then
-- applies the framework V scripts newer than it; db/demo-db.sh dump <db> writes it.
-- Schema: the 7 entities of the slice "Contacts" (made once by Hibernate with
-- ddl-auto=update), the framework's tables, the configuration types of
-- AppConfigTypeSeeder, the migration ledger (V0000-V0006, V0016, V0067; the
-- V0067 row by hand, model v5 5.3) and the unique index of CONTACT_2_TAG
-- (Hibernate's update does not create it in SQLite).
-- Configuration: none yet (phase D1b). Seed: none yet (phase D1c).
PRAGMA foreign_keys=OFF;
BEGIN TRANSACTION;
CREATE TABLE address (id integer, city varchar(255), from_year integer, latitude float, longitude float, postal_code varchar(255), primary_address boolean, street varchar(255), to_year integer, type varchar(255) check ((type in ('HOME','WORK','POSTAL','OTHER'))), contact_id bigint, country_id bigint, primary key (id));
CREATE TABLE app_config_object (id integer, code varchar(255) not null, enum_value varchar(255), parent_object_id bigint, type_id bigint not null, primary key (id));
INSERT INTO app_config_object VALUES(1,'default',NULL,NULL,1);
CREATE TABLE app_config_type (id integer, code varchar(255) not null unique, is_collection boolean not null, is_enum boolean not null, field_name varchar(255), java_type varchar(255), parent_type_id bigint, primary key (id));
INSERT INTO app_config_type VALUES(1,'AppConfig',0,0,NULL,'sciens.cyrodracs.appconfig.AppConfig',NULL);
INSERT INTO app_config_type VALUES(2,'DataForm',1,0,'dataForms','sciens.cyrodracs.appconfig.DataForm',1);
INSERT INTO app_config_type VALUES(3,'DataFormElement',1,0,'elements','sciens.cyrodracs.appconfig.DataFormElement',2);
INSERT INTO app_config_type VALUES(4,'DataFormElementType',0,1,'type','sciens.cyrodracs.appconfig.DataFormElementType',3);
INSERT INTO app_config_type VALUES(5,'DataBinding',0,0,'dataBinding','java.lang.String',3);
INSERT INTO app_config_type VALUES(6,'GridDataFormRef',0,0,'dataFormRef','java.lang.String',3);
INSERT INTO app_config_type VALUES(7,'GridAllowAdd',0,0,'allowAdd','java.lang.Boolean',3);
INSERT INTO app_config_type VALUES(8,'ParentReference',0,0,'parentReference','java.lang.String',3);
INSERT INTO app_config_type VALUES(9,'EntityProviderRef',0,0,'entityProviderRef','java.lang.String',3);
INSERT INTO app_config_type VALUES(10,'EntityRendererRef',0,0,'entityRendererRef','java.lang.String',3);
INSERT INTO app_config_type VALUES(11,'DataFormLabel',0,0,'label','java.lang.String',2);
INSERT INTO app_config_type VALUES(12,'DataFormEntityType',0,1,'entity','java.lang.String',2);
INSERT INTO app_config_type VALUES(13,'EntityProvider',1,0,'entityProviders','sciens.cyrodracs.appconfig.EntityProvider',1);
INSERT INTO app_config_type VALUES(14,'EntityProviderEntityType',0,1,'entityType','java.lang.String',13);
INSERT INTO app_config_type VALUES(15,'FilterNode',0,0,'filter','sciens.cyrodracs.appconfig.FilterNode',13);
INSERT INTO app_config_type VALUES(16,'FilterNodeType',0,1,'type','sciens.cyrodracs.appconfig.FilterNodeType',15);
INSERT INTO app_config_type VALUES(17,'FilterField',0,0,'field','java.lang.String',15);
INSERT INTO app_config_type VALUES(18,'FilterOperator',0,1,'operator','sciens.cyrodracs.appconfig.FilterOperator',15);
INSERT INTO app_config_type VALUES(19,'FilterValue',0,0,'value','java.lang.String',15);
INSERT INTO app_config_type VALUES(20,'FilterValueItem',1,0,'values','java.lang.String',15);
INSERT INTO app_config_type VALUES(21,'FilterNodeChildren',1,0,'children','sciens.cyrodracs.appconfig.FilterNode',15);
INSERT INTO app_config_type VALUES(22,'SortField',1,0,'sortFields','sciens.cyrodracs.appconfig.SortField',13);
INSERT INTO app_config_type VALUES(23,'SortFieldField',0,0,'field','java.lang.String',22);
INSERT INTO app_config_type VALUES(24,'SortDirection',0,1,'direction','sciens.cyrodracs.appconfig.SortDirection',22);
INSERT INTO app_config_type VALUES(25,'EntityRenderer',1,0,'entityRenderers','sciens.cyrodracs.appconfig.EntityRenderer',1);
INSERT INTO app_config_type VALUES(26,'EntityRendererEntityType',0,1,'entityType','java.lang.String',25);
INSERT INTO app_config_type VALUES(27,'EntityRendererTemplate',0,0,'template','java.lang.String',25);
INSERT INTO app_config_type VALUES(28,'EntityRendererSearchField',1,0,'searchFields','java.lang.String',25);
INSERT INTO app_config_type VALUES(29,'EntityRendererSortField',1,0,'sortFields','sciens.cyrodracs.appconfig.SortField',25);
INSERT INTO app_config_type VALUES(30,'EntityRendererSortFieldField',0,0,'field','java.lang.String',29);
INSERT INTO app_config_type VALUES(31,'EntityRendererSortFieldDirection',0,1,'direction','sciens.cyrodracs.appconfig.SortDirection',29);
INSERT INTO app_config_type VALUES(32,'ViewNode',1,0,'viewTree','sciens.cyrodracs.appconfig.ViewNode',1);
INSERT INTO app_config_type VALUES(33,'ViewNodeType',0,1,'type','sciens.cyrodracs.appconfig.ViewNodeType',32);
INSERT INTO app_config_type VALUES(34,'ViewNodeLabel',0,0,'label','java.lang.String',32);
INSERT INTO app_config_type VALUES(35,'ViewNodeProviderRef',0,0,'entityProviderRef','java.lang.String',32);
INSERT INTO app_config_type VALUES(36,'ViewNodeDataFormRef',0,0,'dataFormRef','java.lang.String',32);
INSERT INTO app_config_type VALUES(37,'ViewNodeContent',0,0,'content','java.lang.String',32);
INSERT INTO app_config_type VALUES(38,'ViewNodeAllowAdd',0,0,'allowAdd','java.lang.Boolean',32);
INSERT INTO app_config_type VALUES(39,'ViewNodeChildren',1,0,'children','sciens.cyrodracs.appconfig.ViewNode',32);
INSERT INTO app_config_type VALUES(40,'TableColumn',1,0,'tableColumns','sciens.cyrodracs.appconfig.TableColumn',32);
INSERT INTO app_config_type VALUES(41,'TableColumnKey',0,0,'key','java.lang.String',40);
INSERT INTO app_config_type VALUES(42,'TableColumnHeader',0,0,'header','java.lang.String',40);
INSERT INTO app_config_type VALUES(43,'TableColumnRendererRef',0,0,'entityRendererRef','java.lang.String',40);
INSERT INTO app_config_type VALUES(44,'TableColumnRestrictByVisibleRows',0,0,'restrictByVisibleRows','java.lang.Boolean',40);
INSERT INTO app_config_type VALUES(45,'GridTableColumn',1,0,'tableColumns','sciens.cyrodracs.appconfig.TableColumn',3);
INSERT INTO app_config_type VALUES(46,'GridTableColumnKey',0,0,'key','java.lang.String',45);
INSERT INTO app_config_type VALUES(47,'GridTableColumnHeader',0,0,'header','java.lang.String',45);
INSERT INTO app_config_type VALUES(48,'GridTableColumnRendererRef',0,0,'entityRendererRef','java.lang.String',45);
INSERT INTO app_config_type VALUES(49,'GridTableColumnRestrictByVisibleRows',0,0,'restrictByVisibleRows','java.lang.Boolean',45);
INSERT INTO app_config_type VALUES(50,'ContextBinding',1,0,'contextBindings','sciens.cyrodracs.appconfig.ContextBinding',3);
INSERT INTO app_config_type VALUES(51,'ContextBindingTarget',0,0,'target','java.lang.String',50);
INSERT INTO app_config_type VALUES(52,'ContextBindingSource',0,0,'source','java.lang.String',50);
INSERT INTO app_config_type VALUES(53,'ReloadOnChangeOf',1,0,'reloadOnChangeOf','java.lang.String',3);
INSERT INTO app_config_type VALUES(54,'Mandatory',0,0,'mandatory','java.lang.Boolean',3);
INSERT INTO app_config_type VALUES(55,'VisibilityRule',0,0,'visibilityRule','sciens.cyrodracs.appconfig.VisibilityRule',3);
INSERT INTO app_config_type VALUES(56,'VisibilityExpressionRef',0,0,'expressionRef','java.lang.String',55);
INSERT INTO app_config_type VALUES(57,'Editable',0,0,'editable','java.lang.Boolean',3);
INSERT INTO app_config_type VALUES(58,'EditabilityRule',0,0,'editabilityRule','sciens.cyrodracs.appconfig.EditabilityRule',3);
INSERT INTO app_config_type VALUES(59,'EditabilityExpressionRef',0,0,'expressionRef','java.lang.String',58);
INSERT INTO app_config_type VALUES(60,'ValidityRule',0,0,'validityRule','sciens.cyrodracs.appconfig.ValidityRule',3);
INSERT INTO app_config_type VALUES(61,'ValidityExpressionRef',0,0,'expressionRef','java.lang.String',60);
INSERT INTO app_config_type VALUES(62,'FilterExpressionRef',0,0,'expressionRef','java.lang.String',15);
INSERT INTO app_config_type VALUES(63,'FilterInjectableRef',0,0,'filterInjectableRef','java.lang.String',13);
INSERT INTO app_config_type VALUES(64,'Expression',1,0,'expressions','sciens.cyrodracs.appconfig.Expression',1);
INSERT INTO app_config_type VALUES(65,'ExpressionType',0,1,'type','sciens.cyrodracs.appconfig.ExpressionType',64);
INSERT INTO app_config_type VALUES(66,'ExpressionBody',0,0,'expression','java.lang.String',64);
INSERT INTO app_config_type VALUES(67,'InjectableBaseClass',0,1,'baseClass','sciens.cyrodracs.appconfig.InjectableBaseClass',64);
INSERT INTO app_config_type VALUES(68,'ExpressionDescription',0,0,'description','java.lang.String',64);
CREATE TABLE app_user (id integer, created_at timestamp not null, display_name varchar(255) not null, updated_at timestamp not null, username varchar(255) not null unique, primary key (id));
INSERT INTO app_user VALUES(1,1797904326129,'Default User',1797904326129,'default');
CREATE TABLE contact (id integer, active boolean, closed_year integer, email varchar(255), first_name varchar(255), founded_year integer, kind varchar(255) not null check ((kind in ('PERSON','ORGANISATION'))), last_name varchar(255), name varchar(255), newsletter boolean, note varchar(2000), organisation_name varchar(255), website varchar(255), nationality_id bigint, part_of_id bigint, primary key (id));
CREATE TABLE contact_2_tag (id integer, note varchar(255), contact_id bigint, tag_id bigint, primary key (id));
CREATE TABLE country (id integer, calling_code varchar(255), code varchar(255) unique, eu_member boolean, name varchar(255), primary key (id));
CREATE TABLE employment (id integer, from_month varchar(255), job_title varchar(255), to_month varchar(255), type varchar(255) check ((type in ('EMPLOYEE','FREELANCER','INTERN','VOLUNTEER'))), workload_percent integer, employee_id bigint, employer_id bigint, workplace_id bigint, primary key (id));
CREATE TABLE phone_number (id integer, number varchar(255), preferred boolean, type varchar(255) check ((type in ('MOBILE','LANDLINE','FAX'))), contact_id bigint, country_id bigint, primary key (id));
CREATE TABLE tag (id integer, description varchar(255), name varchar(255) unique, primary key (id));
CREATE TABLE db_migration (version TEXT PRIMARY KEY, name TEXT NOT NULL, sha256 TEXT NOT NULL, applied_at TEXT NOT NULL);
INSERT INTO db_migration VALUES('V0000','baseline','c3243b8f0c51574fa071b3eca792c981922ba3ab0ccb201311e7c63799c821ad','2026-12-22 01:52:24');
INSERT INTO db_migration VALUES('V0001','editable_alignment','f1b9239235ff87808359373a23174ab8e6620a5255bf3395fdbb335f33053111','2026-12-22 01:52:24');
INSERT INTO db_migration VALUES('V0002','view_allow_add','aed8c90730118b7c8ac721333fb9c4722ff53b15b548d9707e0526e38a38ad54','2026-12-22 01:52:24');
INSERT INTO db_migration VALUES('V0003','grid_parent_reference','74a68cab618bde468568f9193f6757adb1ccf36e287dc274eac619af0f13544f','2026-12-22 01:52:24');
INSERT INTO db_migration VALUES('V0004','producer_mounts_parent_reference','427fd4a23632b95ae6f67a3cf51a20577c895925e5bfe5038a4f649652f5751d','2026-12-22 01:52:24');
INSERT INTO db_migration VALUES('V0005','grid_data_form','48db703d4777a79b8052aca8fffb2d9c47af8b0ac74bd9da939a0153a166777d','2026-12-22 01:52:24');
INSERT INTO db_migration VALUES('V0006','remove_add_action','2cbb842fd1c1acac72fdbe7cd2a6b6db91f2f581bf6ffa89123d0de06485cb3d','2026-12-22 01:52:24');
INSERT INTO db_migration VALUES('V0016','validity_rule_types','5b4b36f42f78809ef765a6bc5aa16d0b139b83feadb32675881f6f6cf2eeabbe','2026-12-22 01:52:24');
INSERT INTO db_migration VALUES('V0067','entity_type_kinds_text','0119d04c5da406da5e857f5f1f5567fb20207041322d58bd88dc670a3582068f','2026-12-22 01:52:33');
CREATE UNIQUE INDEX uk_contact_2_tag_contact_tag ON contact_2_tag (contact_id, tag_id);
COMMIT;
