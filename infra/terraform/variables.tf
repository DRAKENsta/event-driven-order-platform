variable "aws_region" {
  type        = string
  description = "AWS region for the platform."
  default     = "us-east-1"
}

variable "project" {
  type        = string
  description = "Name prefix for tagged resources."
  default     = "order-saga"
}

variable "environment" {
  type        = string
  description = "Deployment environment name."
  default     = "demo"
}

variable "vpc_cidr" {
  type    = string
  default = "10.40.0.0/16"
}

variable "db_username" {
  type    = string
  default = "ordersaga"
}

variable "db_password" {
  type        = string
  description = "RDS master password. Supply via TF_VAR_db_password; never commit a real value."
  sensitive   = true
  default     = "change-me-before-apply"
}

variable "desired_count" {
  type        = number
  description = "Fargate task count per service."
  default     = 1
}

variable "image_tag" {
  type    = string
  default = "latest"
}
