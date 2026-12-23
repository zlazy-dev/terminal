#!@TERMUX_PREFIX@/bin/sh
# Termux packages are compiled for the "com.termux" app. This rewrites package files in place so that
# they can be installed in the "@TERMUX_PACKAGE_NAME@" app. Check TermuxPrefixRelocator.java for more info.
#
# It is run automatically by apt/pkg before it installs packages, with the package files in stdin.
# It must be run manually before using "dpkg -i":
#   termux-relocate-debs package.deb...

set -e
umask 022
export LC_ALL=C

rules="@TERMUX_PREFIX@/etc/termux-relocate"
work="$(mktemp -d "${TMPDIR:-@TERMUX_PREFIX@/tmp}/termux-relocate-debs.XXXXXX")"
trap 'rm -rf "$work"' EXIT

relocate_deb() {
	deb="$1"
	pkg="$work/pkg"
	rm -rf "$pkg"
	dpkg-deb -R "$deb" "$pkg"

	if [ -d "$pkg/data/data/com.termux" ]; then
		mv "$pkg/data/data/com.termux" "$pkg/data/data/@TERMUX_PACKAGE_NAME@"
	elif ! grep -rqF com.termux "$pkg/DEBIAN"; then
		# Already relocated, or nothing to do
		return 0
	fi
	echo "Relocating ${deb##*/}"

	# A file is only text if it has no NUL byte at all, "grep -I" just checks the start of the file
	find "$pkg" -type f -exec grep -laF com.termux {} + > "$work/files" || true
	while IFS= read -r file; do
		if [ "$(tr -d '\000' < "$file" | wc -c)" -eq "$(wc -c < "$file")" ]; then
			sed -i -E -f "$rules/text.sed" "$file"
		else
			sed -i -E -f "$rules/binary.sed" "$file"
		fi
	done < "$work/files"

	find "$pkg" -type l -lname '*com.termux*' > "$work/links"
	while IFS= read -r link; do
		target="$(readlink "$link" | sed -E -f "$rules/text.sed")"
		ln -sfn "$target" "$link"
	done < "$work/links"

	if [ -f "$pkg/DEBIAN/md5sums" ]; then
		(cd "$pkg" && find data -type f -exec md5sum {} + > DEBIAN/md5sums)
	fi

	chmod 755 "$pkg" "$pkg/DEBIAN"
	dpkg-deb --root-owner-group -Zgzip -z1 -b "$pkg" "$work/new.deb" > /dev/null
	mv -f "$work/new.deb" "$deb"
}

if [ $# -gt 0 ]; then
	for deb in "$@"; do relocate_deb "$deb"; done
else
	cat > "$work/debs"
	while IFS= read -r deb; do
		case "$deb" in *.deb) relocate_deb "$deb" < /dev/null;; esac
	done < "$work/debs"
fi
