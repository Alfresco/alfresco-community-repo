/*
 * #%L
 * Alfresco Repository
 * %%
 * Copyright (C) 2005 - 2016 Alfresco Software Limited
 * %%
 * This file is part of the Alfresco software. 
 * If the software was purchased under a paid Alfresco license, the terms of 
 * the paid license agreement will prevail.  Otherwise, the software is 
 * provided under the following open source license terms:
 * 
 * Alfresco is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Lesser General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 * 
 * Alfresco is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU Lesser General Public License for more details.
 * 
 * You should have received a copy of the GNU Lesser General Public License
 * along with Alfresco. If not, see <http://www.gnu.org/licenses/>.
 * #L%
 */
package org.alfresco.repo.node.getchildren;

import java.util.List;
import java.util.Set;

import org.alfresco.repo.domain.node.AuditablePropertiesEntity;
import org.alfresco.repo.domain.node.NodePropertyEntity;
import org.alfresco.service.cmr.repository.NodeRef;
import org.alfresco.service.cmr.repository.StoreRef;

/**
 * Filterable/Sortable Node Entity
 *
 * Can be optionally filtered/sorted by (up to) three properties - note: sort properties are applied in order
 * 
 * @author jan
 * @since 4.0
 */
public class FilterSortNodeEntity
{
    private Long id; // node id
    private String nodeUuid;
    private Long typeQNameId;

    private AuditablePropertiesEntity auditablePropertiesEntity;
    private NodePropertyEntity prop1;
    private NodePropertyEntity prop2;
    private NodePropertyEntity prop3;

    private String storeProtocol;
    private String storeIdentifier;

    // Supplemental query-related parameters
    private Long parentNodeId;
    private Long prop1qnameId;
    private Long prop2qnameId;
    private Long prop3qnameId;
    private List<Long> childNodeTypeQNameIds;
    private Set<Long> assocTypeQNameIds;
    private String pattern;
    private Long namePropertyQNameId;
    private boolean auditableProps;
    private boolean nodeType;

    private Boolean isPrimary;

    private Set<Long> folderTypeQNameIds;

    // ACL filter (DbSortingGetChildrenCannedQuery): only one of the two lists is set
    private List<Long> aclIncludeIds;
    private List<Long> aclExcludeIds;
    private String aclOwner;
    private Long ownableAspectQNameId;
    private Long ownerPropQNameId;

    /**
     * Default constructor
     */
    public FilterSortNodeEntity()
    {
        auditableProps = false;
    }

    public Long getId()
    {
        return id;
    }

    public void setId(Long id)
    {
        this.id = id;
    }

    public String getNodeUuid()
    {
        return nodeUuid;
    }

    public void setNodeUuid(String nodeUuid)
    {
        this.nodeUuid = nodeUuid;
    }

    public Long getTypeQNameId()
    {
        return typeQNameId;
    }

    public void setTypeQNameId(Long typeQNameId)
    {
        this.typeQNameId = typeQNameId;
    }

    public String getPattern()
    {
        return pattern;
    }

    protected String escape(String s, char escapeChar)
    {
        StringBuilder sb = new StringBuilder();
        int idx = -1;
        int offset = 0;
        do
        {
            idx = s.indexOf(escapeChar, offset);
            if (idx != -1)
            {
                sb.append(s.substring(offset, idx));
                sb.append("\\");
                sb.append(escapeChar);
                offset = idx + 1;
            }
        } while (idx != -1);
        sb.append(s.substring(offset));
        return sb.toString();
    }

    public void setPattern(String pattern)
    {
        if (pattern != null)
        {
            // escape the '%' character with '\' (standard SQL escape character)
            pattern = escape(pattern, '%');
            // replace the wildcard character '*' with the one used in database queries i.e. '%'
            this.pattern = pattern.replace('*', '%');
        }
    }

    public void setAssocTypeQNameIds(Set<Long> assocTypeQNameIds)
    {
        this.assocTypeQNameIds = assocTypeQNameIds;
    }

    public Set<Long> getAssocTypeQNameIds()
    {
        return assocTypeQNameIds;
    }

    public Long getNamePropertyQNameId()
    {
        return namePropertyQNameId;
    }

    public void setNamePropertyQNameId(Long namePropertyQNameId)
    {
        this.namePropertyQNameId = namePropertyQNameId;
    }

    public AuditablePropertiesEntity getAuditablePropertiesEntity()
    {
        return auditablePropertiesEntity;
    }

    public void setAuditablePropertiesEntity(AuditablePropertiesEntity auditablePropertiesEntity)
    {
        this.auditablePropertiesEntity = auditablePropertiesEntity;
    }

    public NodePropertyEntity getProp1()
    {
        return prop1;
    }

    public void setProp1(NodePropertyEntity prop1)
    {
        this.prop1 = prop1;
    }

    public NodePropertyEntity getProp2()
    {
        return prop2;
    }

    public void setProp2(NodePropertyEntity prop2)
    {
        this.prop2 = prop2;
    }

    public NodePropertyEntity getProp3()
    {
        return prop3;
    }

    public void setProp3(NodePropertyEntity prop3)
    {
        this.prop3 = prop3;
    }

    public String getStoreProtocol()
    {
        return storeProtocol;
    }

    public void setStoreProtocol(String storeProtocol)
    {
        this.storeProtocol = storeProtocol;
    }

    public String getStoreIdentifier()
    {
        return storeIdentifier;
    }

    public void setStoreIdentifier(String storeIdentifier)
    {
        this.storeIdentifier = storeIdentifier;
    }

    // Supplemental query-related parameters

    public Long getParentNodeId()
    {
        return parentNodeId;
    }

    public void setParentNodeId(Long parentNodeId)
    {
        this.parentNodeId = parentNodeId;
    }

    public Long getProp1qnameId()
    {
        return prop1qnameId;
    }

    public void setProp1qnameId(Long prop1qnameId)
    {
        this.prop1qnameId = prop1qnameId;
    }

    public Long getProp2qnameId()
    {
        return prop2qnameId;
    }

    public void setProp2qnameId(Long prop2qnameId)
    {
        this.prop2qnameId = prop2qnameId;
    }

    public Long getProp3qnameId()
    {
        return prop3qnameId;
    }

    public void setProp3qnameId(Long prop3qnameId)
    {
        this.prop3qnameId = prop3qnameId;
    }

    public List<Long> getChildNodeTypeQNameIds()
    {
        return childNodeTypeQNameIds;
    }

    public void setChildNodeTypeQNameIds(List<Long> childNodeTypeQNameIds)
    {
        this.childNodeTypeQNameIds = childNodeTypeQNameIds;
    }

    public boolean isAuditableProps()
    {
        return auditableProps;
    }

    public void setAuditableProps(boolean auditableProps)
    {
        this.auditableProps = auditableProps;
    }

    public boolean isNodeType()
    {
        return nodeType;
    }

    public void setNodeType(boolean nodeType)
    {
        this.nodeType = nodeType;
    }

    public Boolean isPrimary()
    {
        return isPrimary;
    }

    public void setIsPrimary(Boolean isPrimary)
    {
        this.isPrimary = isPrimary;
    }

    public Set<Long> getFolderTypeQNameIds()
    {
        return folderTypeQNameIds;
    }

    public void setFolderTypeQNameIds(Set<Long> folderTypeQNameIds)
    {
        this.folderTypeQNameIds = folderTypeQNameIds;
    }

    /**
     * @return if not null, only the children with one of these ACLs (or owned by {@link #getAclOwner()}) are selected; may be empty
     */
    public List<Long> getAclIncludeIds()
    {
        return aclIncludeIds;
    }

    public void setAclIncludeIds(List<Long> aclIncludeIds)
    {
        this.aclIncludeIds = aclIncludeIds;
    }

    /**
     * @return if not null, the children with one of these ACLs are not selected, unless owned by {@link #getAclOwner()}; not empty
     */
    public List<Long> getAclExcludeIds()
    {
        return aclExcludeIds;
    }

    public void setAclExcludeIds(List<Long> aclExcludeIds)
    {
        this.aclExcludeIds = aclExcludeIds;
    }

    /**
     * @return the user whose owned children are always selected by the ACL filter
     */
    public String getAclOwner()
    {
        return aclOwner;
    }

    public void setAclOwner(String aclOwner)
    {
        this.aclOwner = aclOwner;
    }

    public Long getOwnableAspectQNameId()
    {
        return ownableAspectQNameId;
    }

    public void setOwnableAspectQNameId(Long ownableAspectQNameId)
    {
        this.ownableAspectQNameId = ownableAspectQNameId;
    }

    public Long getOwnerPropQNameId()
    {
        return ownerPropQNameId;
    }

    public void setOwnerPropQNameId(Long ownerPropQNameId)
    {
        this.ownerPropQNameId = ownerPropQNameId;
    }

    public NodeRef createNodeRef()
    {
        return new NodeRef(new StoreRef(storeProtocol, storeIdentifier), nodeUuid);
    }
}
