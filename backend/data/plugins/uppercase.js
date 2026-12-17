/**
 * FlowEngine JavaScript node plugin.
 * Drop this file in data/plugins and reload plugins from the Runtime panel.
 */
function readPath(object, path) {
  var current = object;
  var parts = String(path || "payload").replace(/\[(\d+)\]/g, ".$1").split(".");
  for (var i = 0; i < parts.length; i++) {
    if (current === null || current === undefined) return undefined;
    current = current[parts[i]];
  }
  return current;
}

function writePath(object, path, value) {
  var parts = String(path || "payload").replace(/\[(\d+)\]/g, ".$1").split(".");
  var current = object;
  for (var i = 0; i < parts.length - 1; i++) {
    if (current[parts[i]] === null || typeof current[parts[i]] !== "object") {
      current[parts[i]] = {};
    }
    current = current[parts[i]];
  }
  current[parts[parts.length - 1]] = value;
}

module.exports = {
  type: "uppercase",
  name: "Uppercase",
  category: "Custom",
  color: "#DB2777",
  icon: "case-upper",
  description: "Convert a message property to upper case using a JavaScript plugin.",
  inputs: 1,
  outputs: 1,
  outputLabels: ["out"],
  keywords: ["string", "uppercase", "transform"],
  defaults: [
    {
      name: "property",
      label: "Property",
      type: "text",
      defaultValue: "payload",
      required: true,
      help: "Dot path of the value to convert."
    }
  ],

  execute: function (msg, config, node) {
    var property = config.property || "payload";
    var value = readPath(msg, property);
    writePath(msg, property, String(value === undefined ? "" : value).toUpperCase());
    node.status({ fill: "green", shape: "dot", text: "upper" });
    return msg;
  }
};
