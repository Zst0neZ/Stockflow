create table users(
    id bigint generated always as identity primary key,
    username varchar(50) not null,--不重复
    password_hash varchar(100) not null,
    display_name varchar(50) not null,
    enabled bool not null default true,
    auth_version bigint not null default 0,
    created_at timestamptz not null default current_timestamp,
    updated_at timestamptz not null default current_timestamp,

    constraint ck_users_auth_version check ( auth_version >=0 ),
    constraint uk_users_username unique (username),
    constraint ck_users_username check ( length(trim(username))>0 ),
    constraint ck_display_name check ( length(trim(display_name))>0 )
);

create table roles(
    id bigint not null primary key ,
    code varchar(30) not null unique ,
    name varchar(50) not null ,
    constraint  ck_roles_code check ( code in ('admin','operator','viewer')),
    constraint  ck_roles_name check ( length(trim(name))>0 )
);

create table user_roles(
    user_id bigint not null ,
    role_id bigint not null ,
    constraint pk_user_roles primary key (user_id,role_id),
    constraint  fk_user_roles_user foreign key (user_id) references users(id),
    constraint  fk_user_roles_role foreign key (role_id) references roles(id)
);
insert into roles(id,code, name)
values (0,'admin','管理员'),(1,'operator','库存操作员'),(2,'viewer','查看者');

create index idx_user_roles_role_id on user_roles(role_id);
