output "nodes" {
  value = { for role, node in local.nodes : role => {
    name = try(libvirt_domain.node[role].name, null)
    ip   = node.ip
  } }
}
