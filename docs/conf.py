"""Sphinx configuration of the user guide (Read the Docs). Build locally:

    pip install -r docs/requirements.txt
    sphinx-build -W docs docs/_build
"""
import re
from pathlib import Path

# The guide always carries the version of the app it is built with
_gradle = (Path(__file__).parent.parent / "app" / "build.gradle.kts").read_text("utf-8")
release = version = re.search(r'versionName = "([^"]+)"', _gradle).group(1)

project = "Northstar"
author = "Northstar"
project_copyright = "Northstar (GPL-3.0). Maps in the screenshots: OpenAndroMaps, map data © OpenStreetMap contributors"

extensions = ["myst_parser"]
myst_enable_extensions = ["colon_fence", "substitution"]
myst_heading_anchors = 3
myst_substitutions = {"version": release}
exclude_patterns = ["_build", "screenshots"]

html_theme = "furo"
html_title = f"Northstar {release} user guide"
html_logo = "_static/logo.png"
html_favicon = "_static/logo.png"
html_static_path = ["_static"]
html_css_files = ["guide.css"]
html_copy_source = False
html_show_sphinx = False
html_theme_options = {
    # Ice blue, the app's default accent color
    "light_css_variables": {"color-brand-primary": "#00677a", "color-brand-content": "#00677a"},
    "dark_css_variables": {"color-brand-primary": "#8be4f4", "color-brand-content": "#8be4f4"},
    "source_repository": "https://github.com/duc985/Northstar-Offroad-Navigation/",
    "source_branch": "main",
    "source_directory": "docs/",
}
