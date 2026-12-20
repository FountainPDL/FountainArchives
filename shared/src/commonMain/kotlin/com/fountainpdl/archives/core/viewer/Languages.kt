package com.fountainpdl.archives.core.viewer

/** How a language is highlighted. */
enum class Family { CODE, MARKUP, JSON, MARKDOWN, PLAIN }

/**
 * A language the viewer can recognise. [keywords] are only for colouring, not a full grammar.
 * Comments and strings follow the usual rules of each language family.
 */
class Language(
    val name: String,
    val extensions: Set<String> = emptySet(),
    val filenames: Set<String> = emptySet(),
    val shebangs: Set<String> = emptySet(),
    val family: Family = Family.CODE,
    val lineComments: List<String> = emptyList(),
    val blockComment: Pair<String, String>? = null,
    val quotes: String = "\"'",
    val tripleQuotes: Boolean = false,
    val keywords: Set<String> = emptySet(),
    val caseInsensitive: Boolean = false,
    /** Words that, when found in unlabelled text, suggest this language. */
    val signatures: List<String> = emptyList(),
) {
    /** Keywords prepared for the comparison the highlighter makes. */
    val matchKeywords: Set<String> = if (caseInsensitive) keywords.map { it.lowercase() }.toSet() else keywords
}

private fun words(text: String) = text.trim().split(Regex("\\s+")).toSet()

private const val C_COMMENT_START = "/*"
private const val C_COMMENT_END = "*/"
private val cBlock = C_COMMENT_START to C_COMMENT_END

object Languages {
    val plain = Language("Plain text", setOf("txt", "text", "log", "rtf"), family = Family.PLAIN)

    val all: List<Language> = listOf(
        plain,
        Language(
            "Kotlin", setOf("kt", "kts"), lineComments = listOf("//"), blockComment = cBlock, tripleQuotes = true,
            keywords = words("fun val var class object interface enum sealed data open abstract override private public protected internal if else when for while do return break continue in is as null true false this super import package try catch finally throw suspend const lateinit by init companion typealias"),
            signatures = listOf("fun ", "val ", "package ", "import kotlin", "data class"),
        ),
        Language(
            "Java", setOf("java"), lineComments = listOf("//"), blockComment = cBlock,
            keywords = words("public private protected class interface enum extends implements static final abstract void int long double float boolean char byte short new return if else for while do switch case break continue try catch finally throw throws import package null true false this super instanceof synchronized volatile"),
            signatures = listOf("public class", "System.out", "import java", "public static void main"),
        ),
        Language(
            "JavaScript", setOf("js", "mjs", "cjs", "jsx"), shebangs = setOf("node", "deno", "bun"), lineComments = listOf("//"), blockComment = cBlock, quotes = "\"'`",
            keywords = words("function var let const class extends new return if else for while do switch case break continue try catch finally throw import export from default async await yield typeof instanceof in of null undefined true false this super delete void static get set"),
            signatures = listOf("function ", "const ", "console.log", "=> {", "require("),
        ),
        Language(
            "TypeScript", setOf("ts", "tsx", "mts", "cts"), lineComments = listOf("//"), blockComment = cBlock, quotes = "\"'`",
            keywords = words("function var let const class extends implements interface type enum namespace new return if else for while do switch case break continue try catch finally throw import export from default async await typeof instanceof in of null undefined true false this super public private protected readonly abstract as is keyof"),
            signatures = listOf("interface ", ": string", ": number", "export type"),
        ),
        Language(
            "Python", setOf("py", "pyw", "pyi"), shebangs = setOf("python", "python2", "python3"), lineComments = listOf("#"), tripleQuotes = true,
            keywords = words("def class return if elif else for while break continue pass import from as try except finally raise with lambda yield global nonlocal assert del in is not and or None True False async await self"),
            signatures = listOf("def ", "import ", "elif ", "self.", "__name__"),
        ),
        Language(
            "C", setOf("c", "h"), lineComments = listOf("//"), blockComment = cBlock,
            keywords = words("int long short char float double void unsigned signed const static extern struct union enum typedef sizeof return if else for while do switch case break continue goto default volatile register inline NULL"),
            signatures = listOf("#include <", "int main(", "printf(", "malloc("),
        ),
        Language(
            "C++", setOf("cpp", "cc", "cxx", "hpp", "hh", "hxx", "ino"), lineComments = listOf("//"), blockComment = cBlock,
            keywords = words("int long short char float double void bool unsigned signed const static extern struct union enum class namespace template typename using new delete return if else for while do switch case break continue try catch throw public private protected virtual override final nullptr true false auto this operator constexpr"),
            signatures = listOf("#include <iostream>", "std::", "namespace ", "template<"),
        ),
        Language(
            "C#", setOf("cs"), lineComments = listOf("//"), blockComment = cBlock,
            keywords = words("using namespace class struct interface enum public private protected internal static readonly abstract sealed override virtual void int long double float bool string char byte var new return if else for foreach while do switch case break continue try catch finally throw null true false this base async await get set"),
            signatures = listOf("using System", "namespace ", "Console.WriteLine"),
        ),
        Language(
            "Go", setOf("go"), lineComments = listOf("//"), blockComment = cBlock, quotes = "\"'`",
            keywords = words("package import func var const type struct interface map chan go defer return if else for range switch case default break continue select fallthrough nil true false"),
            signatures = listOf("package main", "func ", "fmt."),
        ),
        Language(
            "Rust", setOf("rs"), lineComments = listOf("//"), blockComment = cBlock,
            keywords = words("fn let mut const static struct enum impl trait type use mod pub crate self super return if else for while loop match break continue as in ref move async await where unsafe true false Self"),
            signatures = listOf("fn main", "let mut", "impl ", "println!"),
        ),
        Language(
            "Swift", setOf("swift"), lineComments = listOf("//"), blockComment = cBlock, tripleQuotes = true,
            keywords = words("func var let class struct enum protocol extension import return if else guard for while repeat switch case default break continue in is as try catch throw throws nil true false self super init deinit static public private internal"),
            signatures = listOf("import Foundation", "import SwiftUI", "func ", "guard let"),
        ),
        Language(
            "PHP", setOf("php", "phtml"), shebangs = setOf("php"), lineComments = listOf("//", "#"), blockComment = cBlock,
            keywords = words("function class interface trait extends implements public private protected static abstract final new return if else elseif for foreach while do switch case break continue try catch finally throw namespace use echo null true false this self parent isset empty array"),
            signatures = listOf("<?php", "\$this->", "echo "),
        ),
        Language(
            "Ruby", setOf("rb", "rake", "gemspec"), filenames = setOf("Gemfile", "Rakefile"), shebangs = setOf("ruby"), lineComments = listOf("#"),
            keywords = words("def class module end if elsif else unless case when while until for in do begin rescue ensure raise return yield self nil true false require include extend attr_accessor puts and or not"),
            signatures = listOf("def ", "end\n", "puts ", "require '"),
        ),
        Language(
            "Dart", setOf("dart"), lineComments = listOf("//"), blockComment = cBlock,
            keywords = words("class extends implements with mixin abstract void int double bool String var final const late static new return if else for while do switch case break continue try catch finally throw import export async await null true false this super"),
            signatures = listOf("import 'package:", "void main()", "Widget build("),
        ),
        Language(
            "Lua", setOf("lua"), shebangs = setOf("lua"), lineComments = listOf("--"), blockComment = "--[[" to "]]",
            keywords = words("function local end if then else elseif for while do repeat until return break in and or not nil true false"),
            signatures = listOf("local function", "end\n", "require("),
        ),
        Language(
            "Perl", setOf("pl", "pm"), shebangs = setOf("perl"), lineComments = listOf("#"),
            keywords = words("sub my our local use package return if elsif else unless for foreach while until last next die print"),
            signatures = listOf("use strict;", "my \$", "sub "),
        ),
        Language(
            "R", setOf("r"), lineComments = listOf("#"),
            keywords = words("function if else for while repeat break next return TRUE FALSE NULL NA in library"),
            signatures = listOf("<- function", "library("),
        ),
        Language(
            "Shell", setOf("sh", "bash", "zsh", "ksh", "fish"), filenames = setOf(".bashrc", ".zshrc", ".profile", ".bash_profile"), shebangs = setOf("sh", "bash", "zsh", "ksh", "dash", "fish"),
            lineComments = listOf("#"),
            keywords = words("if then else elif fi for while until do done case esac in function return exit export local readonly echo cd set unset source alias"),
            signatures = listOf("#!/bin/", "echo \"", "fi\n", "then\n"),
        ),
        Language(
            "Batch", setOf("bat", "cmd"), lineComments = listOf("REM ", "::"), caseInsensitive = true, quotes = "\"",
            keywords = words("echo set if else for goto call exit pause rem setlocal endlocal cd md rd del copy move not exist errorlevel"),
            signatures = listOf("@echo off"),
        ),
        Language(
            "PowerShell", setOf("ps1", "psm1"), lineComments = listOf("#"), blockComment = "<#" to "#>", caseInsensitive = true,
            keywords = words("function param if else elseif foreach for while do switch return break continue try catch finally throw begin process end \$true \$false \$null"),
            signatures = listOf("Write-Host", "param("),
        ),
        Language(
            "SQL", setOf("sql"), lineComments = listOf("--"), blockComment = cBlock, caseInsensitive = true,
            keywords = words("select from where insert into values update set delete create table alter drop index view join inner left right outer on group by order having limit offset union all distinct as and or not null is in like between exists primary key foreign references default"),
            signatures = listOf("SELECT ", "INSERT INTO", "CREATE TABLE"),
        ),
        Language(
            "Makefile", setOf("mk"), filenames = setOf("Makefile", "makefile", "GNUmakefile"), lineComments = listOf("#"),
            keywords = words("ifeq ifneq ifdef ifndef else endif include define endef export"),
        ),
        Language(
            "Dockerfile", setOf("dockerfile"), filenames = setOf("Dockerfile"), lineComments = listOf("#"), caseInsensitive = true,
            keywords = words("from run cmd label expose env add copy entrypoint volume user workdir arg onbuild stopsignal healthcheck shell as"),
            signatures = listOf("FROM ", "RUN "),
        ),
        Language(
            "Gradle", setOf("gradle"), lineComments = listOf("//"), blockComment = cBlock,
            keywords = words("plugins dependencies repositories android implementation api apply plugin task def if else for while return"),
            signatures = listOf("implementation(", "plugins {"),
        ),
        Language(
            "YAML", setOf("yml", "yaml"), lineComments = listOf("#"),
            keywords = words("true false null yes no on off"),
            signatures = listOf(": \n", "- name:", "---\n"),
        ),
        Language(
            "TOML", setOf("toml"), lineComments = listOf("#"), tripleQuotes = true,
            keywords = words("true false"),
            signatures = listOf("[package]", "[[", "\" = "),
        ),
        Language(
            "INI / properties", setOf("ini", "cfg", "conf", "properties", "env", "editorconfig", "gitconfig"), lineComments = listOf("#", ";"),
            keywords = words("true false"),
        ),
        Language(
            "CSS", setOf("css"), lineComments = emptyList(), blockComment = cBlock,
            keywords = words("important inherit initial auto none block inline flex grid absolute relative fixed solid"),
            signatures = listOf("{\n  color:", "margin:", "padding:"),
        ),
        Language("SCSS / Sass", setOf("scss", "sass", "less"), lineComments = listOf("//"), blockComment = cBlock, keywords = words("import mixin include extend if else for each while function return")),
        Language("HTML", setOf("html", "htm", "xhtml", "vue", "svelte"), family = Family.MARKUP, signatures = listOf("<!doctype html", "<html", "<div", "<body")),
        Language("XML", setOf("xml", "xsd", "xsl", "xslt", "plist", "rss", "atom", "svg", "kml", "gpx", "fxml", "resx", "csproj", "pom"), family = Family.MARKUP, signatures = listOf("<?xml")),
        Language("JSON", setOf("json", "jsonc", "json5", "geojson", "webmanifest", "map", "ipynb"), family = Family.JSON, lineComments = listOf("//"), blockComment = cBlock, keywords = words("true false null")),
        Language("Markdown", setOf("md", "markdown", "mdx"), family = Family.MARKDOWN),
        Language("CSV", setOf("csv", "tsv"), family = Family.PLAIN),
        Language("Diff / patch", setOf("diff", "patch"), family = Family.PLAIN),
        Language("LaTeX", setOf("tex", "sty", "cls", "bib"), lineComments = listOf("%"), keywords = words("begin end section subsection documentclass usepackage")),
        Language("Smali", setOf("smali"), lineComments = listOf("#"), keywords = words("class super method end field invoke-virtual invoke-static invoke-direct const return-void return move")),
        Language("Protobuf", setOf("proto"), lineComments = listOf("//"), blockComment = cBlock, keywords = words("syntax package import message enum service rpc returns option optional required repeated oneof map")),
        Language("GraphQL", setOf("graphql", "gql"), lineComments = listOf("#"), keywords = words("query mutation subscription type input enum interface union scalar schema fragment on")),
        Language("Haskell", setOf("hs"), lineComments = listOf("--"), blockComment = "{-" to "-}", keywords = words("module import where let in if then else case of do data type newtype class instance deriving")),
        Language("Scala", setOf("scala", "sc"), lineComments = listOf("//"), blockComment = cBlock, keywords = words("def val var class object trait extends with case match if else for while yield return import package new null true false this super override private protected implicit lazy")),
        Language("Groovy", setOf("groovy"), lineComments = listOf("//"), blockComment = cBlock, keywords = words("def class interface enum extends implements import package return if else for while switch case break continue try catch finally throw null true false this super new")),
        Language("Objective-C", setOf("m", "mm"), lineComments = listOf("//"), blockComment = cBlock, keywords = words("interface implementation end property synthesize selector self super nil YES NO import include if else for while return")),
        Language("Assembly", setOf("asm", "s"), lineComments = listOf(";", "#"), caseInsensitive = true, keywords = words("mov add sub mul div push pop call ret jmp je jne cmp lea int nop section global")),
        Language("Elixir", setOf("ex", "exs"), lineComments = listOf("#"), keywords = words("def defp defmodule do end fn if else case cond when with import alias use require nil true false")),
        Language("Clojure", setOf("clj", "cljs", "edn"), lineComments = listOf(";"), keywords = words("def defn let fn if do loop recur ns require nil true false")),
        Language("Visual Basic", setOf("vb", "bas"), lineComments = listOf("'"), caseInsensitive = true, quotes = "\"", keywords = words("Dim As Sub Function End If Then Else For Next While Do Loop Return Class Module Imports Public Private New")),
    )

    private val byExtension: Map<String, Language> = buildMap { all.forEach { l -> l.extensions.forEach { putIfAbsent(it, l) } } }
    private val byFilename: Map<String, Language> = buildMap { all.forEach { l -> l.filenames.forEach { put(it, l) } } }

    fun byExtension(extension: String): Language? = byExtension[extension.lowercase()]
    fun byFilename(name: String): Language? = byFilename[name]
}
