terraform {
  required_version = ">= 1.8.0" # 1.8+ allows variables inside the encryption block

  required_providers {
    azurerm = {
      source  = "hashicorp/azurerm"
      version = "~> 4.50"
    }
    azapi = {
      source  = "Azure/azapi"
      version = "~> 2.5"
    }
    random = {
      source  = "hashicorp/random"
      version = "~> 3.6"
    }
  }

  # Remote state in the bootstrap storage account. Values come from backend/*.hcl:
  #   tofu init -backend-config=backend/primary.hcl
  backend "azurerm" {}

  # OpenTofu-only feature: the state file is encrypted on the client BEFORE it is
  # uploaded. State contains resource ids and sometimes secrets, so even someone
  # with read access to the storage account sees only ciphertext.
  encryption {
    key_provider "pbkdf2" "main" {
      passphrase = var.state_passphrase
    }
    method "aes_gcm" "main" {
      keys = key_provider.pbkdf2.main
    }
    state {
      method   = method.aes_gcm.main
      enforced = true
    }
    plan {
      method   = method.aes_gcm.main
      enforced = true
    }
  }
}
