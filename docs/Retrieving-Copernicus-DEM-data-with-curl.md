# Retrieving data products from Copernicus DEM with curl

This document describes how to obtain data products from [Copernicus DEM](https://dataspace.copernicus.eu/explore-data/data-collections/copernicus-contributing-missions/collections-description/COP-DEM), particularly from the DTED datasets, using [curl](https://curl.se/) on Linux.

The prerequisite is an activated account at [Copernicus Data Space Ecosyste (CDSE)](https://dataspace.copernicus.eu/) with granted access to _General Public Copernicus Contributing Mission_.

## Store CDSE credentials in environment variables

```Bash
export USER='YOUR CDSE USERNAME'
export PW='YOUR CDSE PASSWORD'
```

## Obtain CDSE access token

```Bash
curl -X POST "https://identity.dataspace.copernicus.eu/auth/realms/CDSE/protocol/openid-connect/token" \
  -H "Content-Type: application/x-www-form-urlencoded" \
  -d "client_id=cdse-public" \
  -d "username=$USER" \
  -d "password=$PW" \
  -d "grant_type=password"
```

From the JSON response, retrieve the (long) value of the parameter `access_token` and store it in an environment variable. The access token will typically be valid for 30 minutes.

```Bash
export TOKEN='ACCESS TOKEN COPIED FROM CDSE IDENTITY RESPONSE'
```

## List available data products for elevation tile of interest

Store tile ID and Copernicus product type in environment variables, e.g.:

```Bash
export TILE='N51_E010'
export PRODUCT_TYPE='SAR_DTE_30_615C'
```

For product type use ([Copernicus DEM Documentation](https://documentation.dataspace.copernicus.eu/Data/Others/CCM.html#copernicus-dem)):

- `COP-DEM_GLO-30-DTED` = `SAR_DTE_30_615C` (1 arc-second DTED)
- `COP-DEM_GLO-90-DTED` = `SAR_DTE_90_61F6` (3 arc-seconds DTED)

### List all available data products

```Bash
curl -G 'https://catalogue.dataspace.copernicus.eu/odata/v1/Products' \
  --data-urlencode "\$filter=Attributes/OData.CSC.StringAttribute/any(att:att/Name eq 'gridId' and att/OData.CSC.StringAttribute/Value eq '${TILE}') and Attributes/OData.CSC.StringAttribute/any(att:att/Name eq 'productType' and att/OData.CSC.StringAttribute/Value eq '${PRODUCT_TYPE}')" \
  --data-urlencode '$select=Id,Name,ModificationDate,PublicationDate,Online,ContentLength,Checksum' \
  -H "Authorization: Bearer $TOKEN"
```

### Only list the most recent online data product

```Bash
curl -G 'https://catalogue.dataspace.copernicus.eu/odata/v1/Products' \
  --data-urlencode "\$filter=Attributes/OData.CSC.StringAttribute/any(att:att/Name eq 'gridId' and att/OData.CSC.StringAttribute/Value eq '${TILE}') and Attributes/OData.CSC.StringAttribute/any(att:att/Name eq 'productType' and att/OData.CSC.StringAttribute/Value eq '${PRODUCT_TYPE}') and Online eq true" \
  --data-urlencode '$select=Id,Name,ModificationDate,PublicationDate,ContentLength,Checksum' \
  --data-urlencode '$orderby=PublicationDate desc' \
  --data-urlencode '$top=1' \
  -H "Authorization: Bearer $TOKEN"
```

## Download the elevation tile of interest

From the JSON response, retrieve the value of the parameter `Id`, e.g. `7a5e952a-993b-42f9-840a-75132c5f8808` and store it in an environment variable.

```Bash
export PRODUCT_ID='RETRIEVED DATA PRODUCT ID'
```

Then download the zipped tile into the current directory:

```Bash
curl --fail --location --retry 3 \
  -H "Authorization: Bearer $TOKEN" \
  "https://download.dataspace.copernicus.eu/odata/v1/Products(${PRODUCT_ID})/\$value" -o "${TILE}_DTED.zip"
```
