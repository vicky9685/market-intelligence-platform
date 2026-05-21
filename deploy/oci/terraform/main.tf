# ═══════════════════════════════════════════════════════════════════════════════
# Terraform: OCI Always-Free Tier Infrastructure
# Provisions: VCN, Subnet, Security Lists, Ampere A1.Flex VM
#
# Prerequisites:
#   1. terraform init
#   2. Copy terraform.tfvars.example → terraform.tfvars and fill values
#   3. terraform plan && terraform apply
# ═══════════════════════════════════════════════════════════════════════════════

terraform {
  required_version = ">= 1.5"
  required_providers {
    oci = {
      source  = "oracle/oci"
      version = "~> 6.0"
    }
  }
}

# ── Provider ──────────────────────────────────────────────────────────────────
provider "oci" {
  tenancy_ocid     = var.tenancy_ocid
  user_ocid        = var.user_ocid
  fingerprint      = var.fingerprint
  private_key_path = var.private_key_path
  region           = var.region
}

# ── Variables ─────────────────────────────────────────────────────────────────
variable "tenancy_ocid"     { description = "OCI Tenancy OCID" }
variable "user_ocid"        { description = "OCI User OCID" }
variable "fingerprint"      { description = "API key fingerprint" }
variable "private_key_path" { description = "Path to OCI API private key PEM" }
variable "region"           { default = "ap-mumbai-1" }
variable "compartment_id"   { description = "Compartment OCID (use tenancy OCID for root)" }
variable "ssh_public_key"   { description = "Your SSH public key for VM access" }
variable "repo_url"         { description = "GitHub repo URL to clone" }
variable "ollama_model"     { default = "llama3.2:3b" }

# ── Data: Availability Domain ─────────────────────────────────────────────────
data "oci_identity_availability_domains" "ads" {
  compartment_id = var.tenancy_ocid
}

# ── Data: Oracle Linux 9 ARM image ───────────────────────────────────────────
data "oci_core_images" "oracle_linux_9_arm" {
  compartment_id           = var.compartment_id
  operating_system         = "Oracle Linux"
  operating_system_version = "9"
  shape                    = "VM.Standard.A1.Flex"
  sort_by                  = "TIMECREATED"
  sort_order               = "DESC"
}

# ── VCN (Virtual Cloud Network) ───────────────────────────────────────────────
resource "oci_core_vcn" "mip_vcn" {
  compartment_id = var.compartment_id
  cidr_block     = "10.0.0.0/16"
  display_name   = "mip-vcn"
  dns_label      = "mipvcn"

  freeform_tags = { "project" = "market-intelligence-platform" }
}

# ── Internet Gateway ──────────────────────────────────────────────────────────
resource "oci_core_internet_gateway" "mip_igw" {
  compartment_id = var.compartment_id
  vcn_id         = oci_core_vcn.mip_vcn.id
  display_name   = "mip-igw"
  enabled        = true
}

# ── Route Table ───────────────────────────────────────────────────────────────
resource "oci_core_route_table" "mip_rt" {
  compartment_id = var.compartment_id
  vcn_id         = oci_core_vcn.mip_vcn.id
  display_name   = "mip-route-table"

  route_rules {
    destination       = "0.0.0.0/0"
    destination_type  = "CIDR_BLOCK"
    network_entity_id = oci_core_internet_gateway.mip_igw.id
  }
}

# ── Security List (Firewall Rules) ────────────────────────────────────────────
resource "oci_core_security_list" "mip_sl" {
  compartment_id = var.compartment_id
  vcn_id         = oci_core_vcn.mip_vcn.id
  display_name   = "mip-security-list"

  # Allow all outbound traffic
  egress_security_rules {
    protocol    = "all"
    destination = "0.0.0.0/0"
  }

  # SSH (restrict to your IP in production!)
  ingress_security_rules {
    protocol = "6"    # TCP
    source   = "0.0.0.0/0"
    tcp_options { min = 22; max = 22 }
    description = "SSH access"
  }

  # HTTP
  ingress_security_rules {
    protocol = "6"
    source   = "0.0.0.0/0"
    tcp_options { min = 80; max = 80 }
    description = "HTTP"
  }

  # HTTPS
  ingress_security_rules {
    protocol = "6"
    source   = "0.0.0.0/0"
    tcp_options { min = 443; max = 443 }
    description = "HTTPS"
  }

  # Spring Boot direct access (optional, for debugging)
  ingress_security_rules {
    protocol = "6"
    source   = "0.0.0.0/0"
    tcp_options { min = 8080; max = 8080 }
    description = "Spring Boot API (direct)"
  }

  # ICMP (ping)
  ingress_security_rules {
    protocol    = "1"
    source      = "0.0.0.0/0"
    icmp_options { type = 3; code = 4 }
  }
  ingress_security_rules {
    protocol = "1"
    source   = "10.0.0.0/16"
    icmp_options { type = 3 }
  }
}

# ── Subnet ────────────────────────────────────────────────────────────────────
resource "oci_core_subnet" "mip_subnet" {
  compartment_id    = var.compartment_id
  vcn_id            = oci_core_vcn.mip_vcn.id
  cidr_block        = "10.0.1.0/24"
  display_name      = "mip-subnet"
  dns_label         = "mipsubnet"
  route_table_id    = oci_core_route_table.mip_rt.id
  security_list_ids = [oci_core_security_list.mip_sl.id]
}

# ── Ampere A1.Flex VM (Always Free: 4 OCPU + 24GB RAM) ───────────────────────
resource "oci_core_instance" "mip_vm" {
  compartment_id      = var.compartment_id
  availability_domain = data.oci_identity_availability_domains.ads.availability_domains[0].name
  display_name        = "mip-server"
  shape               = "VM.Standard.A1.Flex"    # ARM — Always Free

  shape_config {
    ocpus         = 4     # Max free: 4 OCPU total across all A1 instances
    memory_in_gbs = 24    # Max free: 24 GB total
  }

  source_details {
    source_type = "image"
    source_id   = data.oci_core_images.oracle_linux_9_arm.images[0].id
    # 200GB boot volume — Always Free includes 200GB block storage total
    boot_volume_size_in_gbs = 100
  }

  create_vnic_details {
    subnet_id        = oci_core_subnet.mip_subnet.id
    assign_public_ip = true
    display_name     = "mip-vnic"
  }

  metadata = {
    ssh_authorized_keys = var.ssh_public_key
    user_data = base64encode(templatefile("${path.module}/cloud-init.yaml", {
      repo_url     = var.repo_url
      ollama_model = var.ollama_model
    }))
  }

  freeform_tags = {
    project     = "market-intelligence-platform"
    environment = "production"
    tier        = "always-free"
  }
}

# ── Outputs ───────────────────────────────────────────────────────────────────
output "vm_public_ip" {
  description = "Public IP of the MIP server"
  value       = oci_core_instance.mip_vm.public_ip
}

output "ssh_command" {
  description = "SSH command to connect"
  value       = "ssh -i ~/.ssh/oci_key opc@${oci_core_instance.mip_vm.public_ip}"
}

output "app_url" {
  description = "Application URL (after DNS setup)"
  value       = "http://${oci_core_instance.mip_vm.public_ip}:8080"
}
