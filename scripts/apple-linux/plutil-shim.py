#!/usr/bin/env python3
"""Runner-local /usr/bin/plutil for x86sim Swift Build script phases.

x86sim's plutil reads only XML, binary and JSON plists, not the OpenStep text format of .strings
files (ios-linux/ios-on-linux#15). This shim handles `plutil -convert FORMAT [-o OUT] IN` itself
when IN is a .strings-style text plist, and passes every other call to `x86sim tool plutil`.
Env: X86SIM_BIN (the pinned x86sim wrapper).
"""
import os
import plistlib
import sys

FORMATS = {"binary1": plistlib.FMT_BINARY, "xml1": plistlib.FMT_XML}
ESCAPES = {"n": "\n", "t": "\t", "r": "\r", "a": "\a", "b": "\b", "f": "\f", "v": "\v",
           '"': '"', "\\": "\\", "'": "'"}
UNQUOTED = set("abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789_$+/:.-")


def decode(data):
    if data.startswith((b"\xff\xfe", b"\xfe\xff")):
        return data.decode("utf-16")
    return data.decode("utf-8-sig")


class Parser:
    def __init__(self, text):
        self.text, self.at = text, 0

    def fail(self, message):
        raise ValueError(f"{message} at offset {self.at}")

    def skip(self):
        text = self.text
        while self.at < len(text):
            if text[self.at].isspace():
                self.at += 1
            elif text.startswith("//", self.at):
                end = text.find("\n", self.at)
                self.at = len(text) if end < 0 else end + 1
            elif text.startswith("/*", self.at):
                end = text.find("*/", self.at + 2)
                if end < 0:
                    self.fail("unterminated comment")
                self.at = end + 2
            else:
                return

    def peek(self):
        self.skip()
        return self.text[self.at] if self.at < len(self.text) else ""

    def expect(self, char):
        if self.peek() != char:
            self.fail(f"expected {char!r}")
        self.at += 1

    def string(self):
        quote = self.text[self.at]
        self.at += 1
        out = []
        while True:
            if self.at >= len(self.text):
                self.fail("unterminated string")
            char = self.text[self.at]
            self.at += 1
            if char == quote:
                return "".join(out)
            if char != "\\":
                out.append(char)
                continue
            if self.at >= len(self.text):
                self.fail("unterminated escape")
            code = self.text[self.at]
            self.at += 1
            if code in ESCAPES:
                out.append(ESCAPES[code])
            elif code in "Uu":
                digits = self.text[self.at:self.at + 4]
                if len(digits) != 4 or any(c not in "0123456789abcdefABCDEF" for c in digits):
                    self.fail("bad \\U escape")
                out.append(chr(int(digits, 16)))
                self.at += 4
            elif code in "01234567":
                end = self.at
                while end < self.at + 2 and end < len(self.text) and self.text[end] in "01234567":
                    end += 1
                out.append(chr(int(code + self.text[self.at:end], 8)))
                self.at = end
            else:
                out.append(code)

    def value(self):
        char = self.peek()
        if char in "\"'":
            return self.string()
        if char == "{":
            self.at += 1
            return self.entries("}")
        if char == "(":
            self.at += 1
            items = []
            while self.peek() != ")":
                items.append(self.value())
                if self.peek() == ",":
                    self.at += 1
                elif self.peek() != ")":
                    self.fail("expected ',' or ')'")
            self.at += 1
            return items
        if char == "<":
            end = self.text.find(">", self.at)
            if end < 0:
                self.fail("unterminated data")
            hexdigits = "".join(self.text[self.at + 1:end].split())
            self.at = end + 1
            return bytes.fromhex(hexdigits)
        start = self.at
        while self.at < len(self.text) and self.text[self.at] in UNQUOTED:
            self.at += 1
        if start == self.at:
            self.fail("expected a value")
        return self.text[start:self.at]

    def entries(self, close):
        result = {}
        while self.peek() != close:
            if close == "" and self.at >= len(self.text):
                break
            key = self.value()
            if not isinstance(key, str):
                self.fail("dictionary keys must be strings")
            if self.peek() == ";":  # a strings-file "key"; line maps the key to itself
                result[key] = key
            else:
                self.expect("=")
                result[key] = self.value()
            self.expect(";")
        if close:
            self.at += 1
        return result

    def document(self):
        if self.peek() in "{(<" and self.peek():
            value = self.value()
            if self.peek():
                self.fail("trailing content")
            return value
        return self.entries("")


def load_text_plist(data):
    return Parser(decode(data)).document()


def convert(args):
    """(format, output, input) for `-convert FORMAT [-o OUT] IN`, else None."""
    if len(args) not in (3, 5) or args[0] != "-convert" or args[1] not in FORMATS:
        return None
    if len(args) == 5:
        if args[2] != "-o":
            return None
        return args[1], args[3], args[4]
    return args[1], args[2], args[2]


def main(args):
    request = convert(args)
    if request:
        fmt, output, source = request
        with open(source, "rb") as handle:
            data = handle.read()
        try:
            plistlib.loads(data)
        except Exception:  # noqa: BLE001 - not XML or binary: the OpenStep text format x86sim cannot read
            value = load_text_plist(data)
            with open(output, "wb") as handle:
                plistlib.dump(value, handle, fmt=FORMATS[fmt], sort_keys=False)
            return 0
    os.execv(os.environ["X86SIM_BIN"], [os.environ["X86SIM_BIN"], "tool", "plutil", *args])
    return 127


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
