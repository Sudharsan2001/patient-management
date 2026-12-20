const { App, BootstraplessSynthesizer, CfnOutput, CfnParameter, Fn, Stack, Tags } = require('aws-cdk-lib');
const ec2 = require('aws-cdk-lib/aws-ec2');

const app = new App({ outdir: process.env.CDK_OUTDIR || 'cdk.out', analyticsReporting: false });

function network(stack) {
  const vpc = new ec2.CfnVPC(stack, 'Vpc', {
    cidrBlock: '10.42.0.0/24', enableDnsHostnames: true, enableDnsSupport: true,
  });
  const subnet = new ec2.CfnSubnet(stack, 'Subnet', {
    vpcId: vpc.ref, cidrBlock: '10.42.0.0/26',
  });
  return { vpc, subnet };
}

const local = new Stack(app, 'PatientLocalStack', { synthesizer: new BootstraplessSynthesizer() });
const localNet = network(local);
new CfnOutput(local, 'VpcId', { value: localNet.vpc.ref });
new CfnOutput(local, 'SubnetId', { value: localNet.subnet.ref });

const stack = new Stack(app, 'PatientManagement', { synthesizer: new BootstraplessSynthesizer() });
Tags.of(stack).add('Project', 'patient-management');
const { vpc, subnet } = network(stack);
const key = new CfnParameter(stack, 'SshKeyName', { type: 'AWS::EC2::KeyPair::KeyName' });
const admin = new CfnParameter(stack, 'AdminCidr', {
  type: 'String', allowedPattern: '^(?:[0-9]{1,3}\\.){3}[0-9]{1,3}/32$',
  description: 'Operator public IPv4 as a /32.',
});
const instanceType = new CfnParameter(stack, 'InstanceType', {
  type: 'String', default: 't3.medium', allowedValues: ['t3.medium', 't3a.medium'],
  description: 'Both types provide 2 vCPUs and 4 GiB RAM.',
});
const ami = new CfnParameter(stack, 'AmiId', { type: 'AWS::EC2::Image::Id' });
const internetGateway = new ec2.CfnInternetGateway(stack, 'InternetGateway');
const attachment = new ec2.CfnVPCGatewayAttachment(stack, 'GatewayAttachment', {
  vpcId: vpc.ref, internetGatewayId: internetGateway.ref,
});
const routeTable = new ec2.CfnRouteTable(stack, 'RouteTable', { vpcId: vpc.ref });
const defaultRoute = new ec2.CfnRoute(stack, 'InternetRoute', {
  routeTableId: routeTable.ref, destinationCidrBlock: '0.0.0.0/0', gatewayId: internetGateway.ref,
});
defaultRoute.addDependency(attachment);
const association = new ec2.CfnSubnetRouteTableAssociation(stack, 'SubnetRouteTable', {
  routeTableId: routeTable.ref, subnetId: subnet.ref,
});
const group = new ec2.CfnSecurityGroup(stack, 'SecurityGroup', {
  groupDescription: 'SSH from the approved operator IPv4 only', vpcId: vpc.ref,
  securityGroupIngress: [{ ipProtocol: 'tcp', fromPort: 22, toPort: 22, cidrIp: admin.valueAsString }],
});
const launch = new ec2.CfnLaunchTemplate(stack, 'InstanceMetadataPolicy', {
  launchTemplateData: { metadataOptions: { httpTokens: 'required', httpPutResponseHopLimit: 1 } },
});
const instance = new ec2.CfnInstance(stack, 'Instance', {
  launchTemplate: { launchTemplateId: launch.ref, version: launch.attrLatestVersionNumber },
  instanceType: instanceType.valueAsString, imageId: ami.valueAsString, keyName: key.valueAsString,
  networkInterfaces: [{ deviceIndex: '0', associatePublicIpAddress: true,
    groupSet: [group.attrGroupId], subnetId: subnet.ref }],
  creditSpecification: { cpuCredits: 'standard' },
  blockDeviceMappings: [{ deviceName: '/dev/xvda',
    ebs: { volumeSize: 16, volumeType: 'gp3', encrypted: true, deleteOnTermination: true } }],
  userData: Fn.base64(`#!/bin/bash
set -euo pipefail
dnf install -y docker
systemctl enable --now docker
usermod -aG docker ec2-user
install -d -m 0755 /usr/local/lib/docker/cli-plugins
release=https://github.com/docker/compose/releases/download/v2.40.3
cd /usr/local/lib/docker/cli-plugins
curl --fail --silent --show-error --location "$release/docker-compose-linux-x86_64" -o docker-compose-linux-x86_64
curl --fail --silent --show-error --location "$release/docker-compose-linux-x86_64.sha256" -o docker-compose-linux-x86_64.sha256
sha256sum --check docker-compose-linux-x86_64.sha256
install -m 0755 docker-compose-linux-x86_64 docker-compose
rm docker-compose-linux-x86_64 docker-compose-linux-x86_64.sha256
`),
  propagateTagsToVolumeOnCreation: true,
});
instance.addDependency(defaultRoute);
instance.addDependency(association);
new CfnOutput(stack, 'InstanceId', { value: instance.ref });
new CfnOutput(stack, 'PublicIp', { value: instance.attrPublicIp });
app.synth();
